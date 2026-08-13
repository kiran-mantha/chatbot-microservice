package com.chatbot.extraction.text;

import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Extracts plain text, markdown, JSON, XML, and log files.
 * Produces a single document per file with UTF-8 decoding.
 */
@Component
public class MarkdownTextExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(MarkdownTextExtractor.class);

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.TEXT;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        String filename = source.getFileName();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.openStream(), StandardCharsets.UTF_8))) {

            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }

            String text = content.toString().trim();
            if (text.isEmpty()) {
                log.warn("Empty text content in file: {}", filename);
            }

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", filename);
            metadata.put("content_type", "text");

            log.info("Extracted {} chars from text file '{}'", text.length(), filename);
            return List.of(new Document(text, metadata));

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to extract text from '{}': {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException("Text extraction failed: " + filename, e);
        }
    }
}
