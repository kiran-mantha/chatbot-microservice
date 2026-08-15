package com.chatbot.retrieval;

import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.repository.DocumentChunkRepository;
import com.chatbot.service.EmbeddingService;
import com.chatbot.service.HashService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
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
    private final HashService hashService;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public HybridSearchService(EmbeddingService embeddingService,
                                DocumentChunkRepository chunkRepository,
                                HashService hashService) {
        this.embeddingService = embeddingService;
        this.chunkRepository = chunkRepository;
        this.hashService = hashService;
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
        int fetchK = Math.max(topK * 3, 12); // over-fetch for RRF fusion

        // 1. Dense vector search (PGVector HNSW)
        List<Document> denseResults = embeddingService.search(query, fetchK, documentId);
        log.debug("HybridSearch dense results: {}", denseResults.size());

        // 2. BM25 full-text keyword search via native PostgreSQL tsvector
        List<DocumentChunkEntity> keywordResults = Collections.emptyList();
        try {
            keywordResults = chunkRepository.findByKeyword(query, fetchK, documentId);
        } catch (Exception e) {
            log.warn("Keyword search encountered error for query '{}': {}", query, e.getMessage());
        }
        log.debug("HybridSearch keyword results: {}", keywordResults.size());

        // 3. RRF fusion with unified key (chunk_hash / content hash)
        Map<String, Document> candidateDocs = new LinkedHashMap<>();
        Map<String, Double> rrfScores = new HashMap<>();

        // Score dense results
        for (int i = 0; i < denseResults.size(); i++) {
            Document doc = denseResults.get(i);
            String key = getChunkKey(doc);
            candidateDocs.putIfAbsent(key, doc);
            rrfScores.merge(key, 1.0 / (RRF_K + i + 1), Double::sum);
        }

        // Score keyword results
        for (int i = 0; i < keywordResults.size(); i++) {
            DocumentChunkEntity entity = keywordResults.get(i);
            String key = (entity.getChunkHash() != null && !entity.getChunkHash().isBlank())
                    ? entity.getChunkHash()
                    : hashService.sha256(entity.getContent().getBytes(StandardCharsets.UTF_8));

            if (!candidateDocs.containsKey(key)) {
                candidateDocs.put(key, buildMetaDocument(entity, key));
            }
            rrfScores.merge(key, 1.0 / (RRF_K + i + 1), Double::sum);
        }

        // 4. Sort unified candidate list by merged RRF score
        List<Document> merged = candidateDocs.entrySet().stream()
                .sorted(Comparator.comparingDouble(entry -> -rrfScores.getOrDefault(entry.getKey(), 0.0)))
                .map(entry -> {
                    Document doc = entry.getValue();
                    doc.getMetadata().put("rrf_score", rrfScores.getOrDefault(entry.getKey(), 0.0));
                    return doc;
                })
                .limit(topK)
                .collect(Collectors.toList());

        log.info("HybridSearch: {} dense + {} keyword → {} merged results for query '{}'",
                denseResults.size(), keywordResults.size(), merged.size(),
                query.length() > 60 ? query.substring(0, 60) + "..." : query);
        return merged;
    }

    private String getChunkKey(Document doc) {
        Object chunkHash = doc.getMetadata().get("chunk_hash");
        if (chunkHash != null && !chunkHash.toString().isBlank()) {
            return chunkHash.toString();
        }
        if (doc.getContent() != null && !doc.getContent().isBlank()) {
            return hashService.sha256(doc.getContent().getBytes(StandardCharsets.UTF_8));
        }
        return doc.getId() != null ? doc.getId() : UUID.randomUUID().toString();
    }

    private Document buildMetaDocument(DocumentChunkEntity entity, String chunkHash) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("document_id", entity.getDocumentId().toString());
        meta.put("chunk_index", entity.getChunkIndex());
        meta.put("section_title", entity.getSectionTitle() != null ? entity.getSectionTitle() : "");
        meta.put("element_type", entity.getElementType() != null ? entity.getElementType() : "text");
        meta.put("chunk_hash", chunkHash);
        meta.put("retrieval_source", "keyword");
        return new Document(entity.getContent(), meta);
    }
}

