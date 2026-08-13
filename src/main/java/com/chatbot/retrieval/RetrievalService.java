package com.chatbot.retrieval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Orchestrates the full retrieval pipeline:
 * Hybrid Search → Reranking → Context Expansion.
 *
 * <p>Pipeline flow:
 * <ol>
 *   <li>{@link HybridSearchService} — RRF fusion of PGVector dense + PostgreSQL BM25</li>
 *   <li>{@link RerankerService} — Score-based reranking with section diversity</li>
 *   <li>{@link ContextExpansionService} — Neighbor + parent chunk stitching</li>
 * </ol>
 */
@Service
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    private final HybridSearchService hybridSearchService;
    private final RerankerService rerankerService;
    private final ContextExpansionService contextExpansionService;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public RetrievalService(HybridSearchService hybridSearchService,
                            RerankerService rerankerService,
                            ContextExpansionService contextExpansionService) {
        this.hybridSearchService = hybridSearchService;
        this.rerankerService = rerankerService;
        this.contextExpansionService = contextExpansionService;
    }

    /**
     * Execute the full retrieval pipeline for a user query.
     *
     * @param question   user question
     * @param topK       desired number of results before context expansion
     * @param documentId optional document scope filter; null = search all
     * @return context-expanded, reranked list of relevant document chunks
     */
    public List<Document> retrieve(String question, int topK, Long documentId) {
        int effectiveTopK = topK > 0 ? topK : defaultTopK;
        log.info("RetrievalService pipeline: topK={}, documentId={}, query='{}'",
                effectiveTopK, documentId,
                question.length() > 80 ? question.substring(0, 80) + "..." : question);

        // Step 1: Hybrid search (dense + BM25 via RRF)
        List<Document> hybridResults = hybridSearchService.search(question, effectiveTopK, documentId);

        // Step 2: Rerank with section diversity filter
        List<Document> reranked = rerankerService.rerank(question, hybridResults, effectiveTopK);

        // Step 3: Context expansion (fetch neighbors and parent sections)
        List<Document> expanded = contextExpansionService.expand(reranked);

        log.info("Retrieval pipeline complete: hybrid={} → reranked={} → expanded={}",
                hybridResults.size(), reranked.size(), expanded.size());
        return expanded;
    }
}
