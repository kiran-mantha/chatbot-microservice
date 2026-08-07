package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    private final EmbeddingService embeddingService;

    public RetrievalService(EmbeddingService embeddingService) {
        this.embeddingService = embeddingService;
    }

    public List<Document> retrieve(String question, int topK, Long documentId) {
        log.info("RetrievalService retrieving context for question: '{}', topK: {}, documentId: {}", question, topK, documentId);
        List<Document> rawResults = embeddingService.search(question, topK, documentId);
        return rerank(rawResults);
    }

    public List<Document> rerank(List<Document> results) {
        log.debug("Rerank pipeline executed on {} retrieved documents", results != null ? results.size() : 0);
        return results != null ? results : List.of();
    }
}
