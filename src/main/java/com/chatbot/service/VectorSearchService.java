package com.chatbot.service;

import com.chatbot.dto.ChatResponse;
import com.chatbot.dto.DocumentChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VectorSearchService {

    private static final Logger log = LoggerFactory.getLogger(VectorSearchService.class);

    private final EmbeddingService embeddingService;

    public VectorSearchService(EmbeddingService embeddingService) {
        this.embeddingService = embeddingService;
    }

    public void indexDocumentChunk(DocumentChunk chunk) {
        if (chunk == null || chunk.getContent() == null) return;
        embeddingService.store(1L, List.of(new Document(chunk.getContent())));
    }

    public List<ChatResponse.SourceDocument> searchSimilarChunks(List<Float> queryVector, int topK) {
        log.info("VectorSearchService delegating similarity search to EmbeddingService");
        List<Document> docs = embeddingService.search("", topK);
        return docs.stream()
                .map(doc -> ChatResponse.SourceDocument.builder()
                        .fileName((String) doc.getMetadata().getOrDefault("source", "Document"))
                        .content(doc.getContent())
                        .build())
                .toList();
    }
}
