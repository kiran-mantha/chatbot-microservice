package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ChunkService {

    private static final Logger log = LoggerFactory.getLogger(ChunkService.class);

    private int chunkSize = 500;

    @Value("${chatbot.rag.chunk-size}")
    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    private int chunkOverlap = 50;

    @Value("${chatbot.rag.chunk-overlap}")
    public void setChunkOverlap(int chunkOverlap) {
        this.chunkOverlap = chunkOverlap;
    }

    public List<Document> chunk(List<Document> documents) {
        List<Document> chunks = new ArrayList<>();
        if (documents == null || documents.isEmpty()) {
            return chunks;
        }

        for (Document doc : documents) {
            Boolean isTable = (Boolean) doc.getMetadata().getOrDefault("is_table", false);
            String contentType = (String) doc.getMetadata().getOrDefault("content_type", "");

            if (Boolean.TRUE.equals(isTable) || "table".equalsIgnoreCase(contentType)) {
                chunks.addAll(preserveTable(doc));
            } else {
                chunks.addAll(splitText(doc));
            }
        }

        log.info("ChunkService processed {} input documents into {} chunks", documents.size(), chunks.size());
        return chunks;
    }

    public List<Document> preserveTable(Document document) {
        log.debug("Preserving table document intact without splitting");
        Map<String, Object> metadata = new HashMap<>(document.getMetadata());
        metadata.put("is_table_preserved", true);
        return List.of(new Document(document.getContent(), metadata));
    }

    private List<Document> splitText(Document document) {
        List<Document> resultChunks = new ArrayList<>();
        String text = document.getContent();
        if (text == null || text.trim().isEmpty()) {
            return resultChunks;
        }

        int textLength = text.length();
        int start = 0;
        int chunkIdx = 0;

        while (start < textLength) {
            int end = Math.min(start + chunkSize, textLength);
            String chunkContent = text.substring(start, end).trim();

            if (!chunkContent.isEmpty()) {
                Map<String, Object> metadata = new HashMap<>(document.getMetadata());
                metadata.put("chunk_index", chunkIdx++);
                resultChunks.add(new Document(chunkContent, metadata));
            }

            if (end == textLength) break;
            start += (chunkSize - chunkOverlap);
        }

        return resultChunks;
    }
}
