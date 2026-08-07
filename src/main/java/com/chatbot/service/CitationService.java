package com.chatbot.service;

import com.chatbot.dto.CitationResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class CitationService {

    private static final Logger log = LoggerFactory.getLogger(CitationService.class);

    public List<CitationResponse> buildCitations(List<Document> chunks) {
        List<CitationResponse> citations = new ArrayList<>();
        if (chunks == null || chunks.isEmpty()) {
            return citations;
        }

        for (Document chunk : chunks) {
            String sourceName = (String) chunk.getMetadata().getOrDefault("source", "Document");
            Object pageObj = chunk.getMetadata().get("page_number");
            Integer pageNumber = pageObj instanceof Number ? ((Number) pageObj).intValue() : null;
            String contentType = (String) chunk.getMetadata().getOrDefault("content_type", "text");
            
            String content = chunk.getContent();
            String snippet = content != null && content.length() > 200 ? content.substring(0, 200) + "..." : content;

            citations.add(CitationResponse.builder()
                    .sourceName(sourceName)
                    .pageNumber(pageNumber)
                    .contentType(contentType)
                    .snippet(snippet)
                    .build());
        }

        return citations;
    }
}
