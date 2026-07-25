package com.chatbot;

import com.chatbot.service.DocumentIngestionService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DocumentIngestionServiceTest {

    @Test
    public void testTextChunkingLogic() {
        DocumentIngestionService ingestionService = new DocumentIngestionService(null, null);

        String sampleText = "The Java Chatbot Microservice allows seamless integration of RAG architecture. " +
                "It ingests PDF, DOCX, and TXT files, extracts content, generates embeddings, " +
                "and stores vector representations inside an Elasticsearch cluster. " +
                "When a query arrives, top K matching documents are retrieved and passed with guardrails to Gemini AI.";

        List<String> chunks = ingestionService.splitTextIntoChunks(sampleText, 100, 20);

        assertNotNull(chunks);
        assertFalse(chunks.isEmpty());
        assertTrue(chunks.size() >= 2);
        logChunks(chunks);
    }

    private void logChunks(List<String> chunks) {
        System.out.println("Generated " + chunks.size() + " test chunks:");
        for (int i = 0; i < chunks.size(); i++) {
            System.out.println("Chunk [" + i + "]: " + chunks.get(i));
        }
    }
}
