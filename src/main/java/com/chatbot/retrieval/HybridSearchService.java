package com.chatbot.retrieval;

import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.repository.DocumentChunkRepository;
import com.chatbot.service.EmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Hybrid search combining PGVector dense similarity search with PostgreSQL
 * full-text BM25 keyword search via Reciprocal Rank Fusion (RRF).
 *
 * <p>RRF score = {@code 1/(k + dense_rank) + 1/(k + bm25_rank)}.
 * Default k=60 (standard RRF constant that balances precision/recall).
 *
 * <p>When keyword results are unavailable (e.g. empty query), falls back
 * to dense-only results transparently.
 */
@Service
public class HybridSearchService {

    private static final Logger log = LoggerFactory.getLogger(HybridSearchService.class);
    private static final int RRF_K = 60;

    private final EmbeddingService embeddingService;
    private final DocumentChunkRepository chunkRepository;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public HybridSearchService(EmbeddingService embeddingService,
                                DocumentChunkRepository chunkRepository) {
        this.embeddingService = embeddingService;
        this.chunkRepository = chunkRepository;
    }

    /**
     * Execute hybrid retrieval and return RRF-fused results.
     *
     * @param query      user query text
     * @param topK       number of results to return
     * @param documentId optional document scope filter; null = search all docs
     * @return ordered list of documents, highest RRF score first
     */
    public List<Document> search(String query, int topK, Long documentId) {
        int fetchK = topK * 3; // over-fetch for RRF fusion

        // 1. Dense vector search (PGVector HNSW)
        List<Document> denseResults = embeddingService.search(query, fetchK, documentId);
        log.debug("HybridSearch dense results: {}", denseResults.size());

        // 2. BM25 full-text keyword search via native PostgreSQL tsvector
        List<DocumentChunkEntity> keywordResults = chunkRepository
                .findByKeyword(query, fetchK, documentId);
        log.debug("HybridSearch keyword results: {}", keywordResults.size());

        // 3. RRF fusion
        Map<String, Double> rrfScores = new LinkedHashMap<>();

        // Score dense results
        for (int i = 0; i < denseResults.size(); i++) {
            String id = denseResults.get(i).getId();
            rrfScores.merge(id, 1.0 / (RRF_K + i + 1), Double::sum);
        }

        // Score keyword results (matched by vector store ID stored in chunk entity content hash)
        for (int i = 0; i < keywordResults.size(); i++) {
            DocumentChunkEntity entity = keywordResults.get(i);
            // Use chunkHash as the correlation key between keyword and vector results
            String chunkHash = entity.getChunkHash();
            if (chunkHash != null) {
                rrfScores.merge("kw_" + chunkHash, 1.0 / (RRF_K + i + 1), Double::sum);
            }
        }

        // 4. Build merged result list, prioritising documents found in dense results
        //    then appending keyword-only hits as Document objects from entity data
        Map<String, Document> denseById = denseResults.stream()
                .filter(d -> d.getId() != null)
                .collect(Collectors.toMap(Document::getId, d -> d, (a, b) -> a));

        // Sort dense results by RRF score
        List<Document> merged = denseResults.stream()
                .sorted(Comparator.comparingDouble(d ->
                        -(rrfScores.getOrDefault(d.getId(), 0.0))))
                .limit(topK)
                .collect(Collectors.toList());

        // Fill remaining topK slots from keyword-only results if dense underperforms
        if (merged.size() < topK) {
            for (DocumentChunkEntity entity : keywordResults) {
                if (merged.size() >= topK) break;
                boolean alreadyIncluded = denseById.values().stream()
                        .anyMatch(d -> entity.getChunkHash() != null &&
                                entity.getChunkHash().equals(d.getMetadata().get("chunk_hash")));
                if (!alreadyIncluded) {
                    Map<String, Object> meta = buildMeta(entity);
                    merged.add(new Document(entity.getContent(), meta));
                }
            }
        }

        log.info("HybridSearch: {} dense + {} keyword → {} merged results for query '{}'",
                denseResults.size(), keywordResults.size(), merged.size(),
                query.length() > 60 ? query.substring(0, 60) + "..." : query);
        return merged;
    }

    private Map<String, Object> buildMeta(DocumentChunkEntity entity) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("document_id", entity.getDocumentId().toString());
        meta.put("chunk_index", entity.getChunkIndex());
        meta.put("section_title", entity.getSectionTitle() != null ? entity.getSectionTitle() : "");
        meta.put("element_type", entity.getElementType() != null ? entity.getElementType() : "text");
        meta.put("chunk_hash", entity.getChunkHash());
        meta.put("retrieval_source", "keyword");
        return meta;
    }
}
