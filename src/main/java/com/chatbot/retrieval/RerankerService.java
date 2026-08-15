package com.chatbot.retrieval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Reranks retrieved chunks by relevance score.
 *
 * <p><strong>Current implementation:</strong> Score-based sort using metadata
 * {@code distance} (from PGVector) combined with a content-length heuristic
 * (longer, denser chunks preferred over fragments).
 *
 * <p><strong>Upgrade path:</strong> This class is structured to accept a
 * cross-encoder model or Cohere Rerank API — swap {@link #score} to call
 * an external scorer and the rest of the pipeline remains unchanged.
 *
 * <p>Also applies a <em>diversity filter</em>: no more than 2 chunks from
 * the same section unless there are insufficient results, avoiding single-section
 * over-representation in the LLM context.
 */
@Service
public class RerankerService {

    private static final Logger log = LoggerFactory.getLogger(RerankerService.class);
    private static final int MAX_CHUNKS_PER_SECTION = 2;

    /**
     * Rerank and deduplicate retrieved documents.
     *
     * @param query    original user query (for future cross-encoder integration)
     * @param results  retrieved documents to rerank
     * @param topK     final number to return after reranking
     * @return reranked, deduplicated list capped at topK
     */
    public List<Document> rerank(String query, List<Document> results, int topK) {
        if (results == null || results.isEmpty()) {
            return List.of();
        }

        // Score and sort
        List<ScoredDoc> scored = results.stream()
                .map(doc -> new ScoredDoc(doc, score(doc)))
                .sorted(Comparator.comparingDouble(ScoredDoc::score).reversed())
                .toList();

        // Apply section diversity filter
        Map<String, Integer> sectionCount = new HashMap<>();
        List<Document> reranked = new ArrayList<>();

        for (ScoredDoc sd : scored) {
            if (reranked.size() >= topK) break;

            String section = (String) sd.doc().getMetadata()
                    .getOrDefault("section_title", "");
            int count = sectionCount.getOrDefault(section, 0);

            if (section.isEmpty() || count < MAX_CHUNKS_PER_SECTION) {
                reranked.add(sd.doc());
                sectionCount.put(section, count + 1);
            }
        }

        // If diversity filter left us short, fill remaining from overflow
        if (reranked.size() < topK) {
            for (ScoredDoc sd : scored) {
                if (reranked.size() >= topK) break;
                if (!reranked.contains(sd.doc())) {
                    reranked.add(sd.doc());
                }
            }
        }

        log.debug("RerankerService: {} input → {} reranked results", results.size(), reranked.size());
        return reranked;
    }

    /**
     * Score a single document chunk.
     *
     * <p>Current scoring function:
     * <ul>
     *   <li>Base: 1.0 (present in results = positive signal)</li>
     *   <li>+0.3 if distance metadata is present (vector similarity boosted)</li>
     *   <li>+0.1 per 100 chars of content up to 0.4 (denser content preferred)</li>
     *   <li>+0.2 bonus for non-empty section_title (structured content preferred)</li>
     * </ul>
     *
     * @param doc chunk to score
     * @return numeric score; higher is better
     */
    private double score(Document doc) {
        double s = 1.0;

        // RRF score bonus if available (dominant retrieval signal)
        Object rrf = doc.getMetadata().get("rrf_score");
        if (rrf != null) {
            try {
                s += Double.parseDouble(rrf.toString()) * 100.0;
            } catch (NumberFormatException ignored) {}
        }

        // Vector distance bonus (lower distance = higher similarity)
        Object dist = doc.getMetadata().get("distance");
        if (dist != null) {
            try {
                double d = Double.parseDouble(dist.toString());
                s += Math.max(0.0, 0.3 - d * 0.3);
            } catch (NumberFormatException ignored) {}
        }

        // Content density bonus
        int len = doc.getContent() != null ? doc.getContent().length() : 0;
        s += Math.min(0.4, len / 1000.0 * 0.1);

        // Section structure bonus
        String section = (String) doc.getMetadata().getOrDefault("section_title", "");
        if (!section.isEmpty()) {
            s += 0.2;
        }

        return s;
    }

    private record ScoredDoc(Document doc, double score) {}
}
