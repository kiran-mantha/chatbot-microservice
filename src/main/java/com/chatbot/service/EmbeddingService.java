package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    private final VectorStore vectorStore;

    public EmbeddingService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public void store(Long documentId, List<Document> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }

        List<Document> enrichedChunks = new ArrayList<>();
        for (Document chunk : chunks) {
            Map<String, Object> metadata = new HashMap<>(chunk.getMetadata());
            metadata.put("documentId", documentId);
            metadata.put("document_id", documentId.toString());
            enrichedChunks.add(new Document(chunk.getContent(), metadata));
        }

        log.info("Embedding and storing {} chunks for documentId: {} into PGVector", enrichedChunks.size(), documentId);
        vectorStore.add(enrichedChunks);
    }

    public void storeAll(Map<Long, List<Document>> documents) {
        if (documents == null || documents.isEmpty()) return;
        documents.forEach(this::store);
    }

    public void delete(Long documentId) {
        log.info("Deleting vectors for documentId: {}", documentId);
        try {
            List<Document> docs = search("", 1000, documentId);
            if (!docs.isEmpty()) {
                List<String> ids = docs.stream().map(Document::getId).toList();
                vectorStore.delete(ids);
                log.info("Successfully deleted {} vector records for documentId: {}", ids.size(), documentId);
            }
        } catch (Exception e) {
            log.warn("Vector deletion for documentId {} encountered warning: {}", documentId, e.getMessage());
        }
    }

    public List<Document> search(String question, int topK) {
        log.debug("Executing similarity search for query: '{}' with topK={}", question, topK);
        SearchRequest searchRequest = SearchRequest.query(question).withTopK(topK);
        return vectorStore.similaritySearch(searchRequest);
    }

    public List<Document> search(String question, int topK, Long documentId) {
        if (documentId == null) {
            return search(question, topK);
        }
        log.debug("Executing similarity search for query: '{}' with topK={} for documentId={}", question, topK, documentId);
        SearchRequest searchRequest = SearchRequest.query(question)
                .withTopK(topK)
                .withFilterExpression("document_id == '" + documentId + "'");
        return vectorStore.similaritySearch(searchRequest);
    }
}
