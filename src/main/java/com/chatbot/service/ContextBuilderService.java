package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ContextBuilderService {

    private static final Logger log = LoggerFactory.getLogger(ContextBuilderService.class);

    public String build(String question, List<String> history, List<Document> chunks) {
        StringBuilder contextBuilder = new StringBuilder();

        if (history != null && !history.isEmpty()) {
            contextBuilder.append("--- CONVERSATION HISTORY ---\n");
            for (String message : history) {
                contextBuilder.append(message).append("\n");
            }
            contextBuilder.append("\n");
        }

        contextBuilder.append("--- RETRIEVED KNOWLEDGE BASE CONTEXT ---\n");
        if (chunks == null || chunks.isEmpty()) {
            contextBuilder.append("No matching context documents found.\n");
        } else {
            String formattedChunks = chunks.stream()
                    .map(doc -> {
                        Object source = doc.getMetadata().getOrDefault("source", "Document");
                        Object page = doc.getMetadata().getOrDefault("page_number", "");
                        String pageInfo = page.toString().isEmpty() ? "" : " (Page " + page + ")";
                        return String.format("[Source: %s%s]\n%s", source, pageInfo, doc.getContent());
                    })
                    .collect(Collectors.joining("\n\n---\n\n"));
            contextBuilder.append(formattedChunks);
        }

        return contextBuilder.toString();
    }
}
