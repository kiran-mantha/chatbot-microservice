package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Assembles the LLM prompt context from retrieved and expanded document chunks,
 * conversation history, and optional memory summary.
 *
 * <p>Context format (in order):
 * <ol>
 *   <li>Conversation history (most recent N turns)</li>
 *   <li>Retrieved knowledge chunks, grouped with section titles and element types
 *       so the LLM understands document structure</li>
 * </ol>
 */
@Service
public class ContextBuilderService {

    private static final Logger log = LoggerFactory.getLogger(ContextBuilderService.class);

    public String build(String question, List<String> history, List<Document> chunks) {
        StringBuilder ctx = new StringBuilder();

        // --- Conversation History ---
        if (history != null && !history.isEmpty()) {
            ctx.append("--- CONVERSATION HISTORY ---\n");
            for (String message : history) {
                ctx.append(message).append("\n");
            }
            ctx.append("\n");
        }

        // --- Retrieved Knowledge Base Context ---
        ctx.append("--- RETRIEVED KNOWLEDGE BASE CONTEXT ---\n");
        if (chunks == null || chunks.isEmpty()) {
            ctx.append("No matching context documents found.\n");
        } else {
            String formattedChunks = chunks.stream()
                    .map(doc -> {
                        Object source = doc.getMetadata().getOrDefault("source", "Document");
                        Object page = doc.getMetadata().getOrDefault("page_number", "");
                        Object section = doc.getMetadata().getOrDefault("section_title", "");
                        Object elementType = doc.getMetadata().getOrDefault("element_type", "text");

                        // Build a rich source label
                        StringBuilder label = new StringBuilder("[Source: ").append(source);
                        if (!page.toString().isEmpty()) {
                            label.append(", Page ").append(page);
                        }
                        if (!section.toString().isEmpty()) {
                            label.append(", Section: \"").append(section).append("\"");
                        }
                        if (!"text".equals(elementType.toString())) {
                            label.append(" (").append(elementType).append(")");
                        }
                        label.append("]");

                        return label + "\n" + doc.getContent();
                    })
                    .collect(Collectors.joining("\n\n---\n\n"));
            ctx.append(formattedChunks);
        }

        return ctx.toString();
    }
}
