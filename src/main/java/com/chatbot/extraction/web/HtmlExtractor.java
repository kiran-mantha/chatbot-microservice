package com.chatbot.extraction.web;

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
 * Extracts clean text from HTML content (uploaded .html files or fetched web pages).
 * Uses {@link HtmlCleaner} to strip boilerplate while preserving structure.
 */
@Component
public class HtmlExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(HtmlExtractor.class);

    private final HtmlCleaner htmlCleaner;

    public HtmlExtractor(HtmlCleaner htmlCleaner) {
        this.htmlCleaner = htmlCleaner;
    }

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.HTML;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        String filename = source.getFileName();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.openStream(), StandardCharsets.UTF_8))) {

            StringBuilder html = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                html.append(line).append("\n");
            }

            String cleanText = htmlCleaner.clean(html.toString());

            if (cleanText.isEmpty()) {
                throw new DocumentExtractionException("HTML produced no extractable text: " + filename);
            }

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", source.getSourceUri().map(Object::toString).orElse(filename));
            metadata.put("content_type", "html");

            log.info("Extracted {} chars of clean text from HTML '{}'", cleanText.length(), filename);
            return List.of(new Document(cleanText, metadata));

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to extract HTML '{}': {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException("HTML extraction failed: " + filename, e);
        }
    }
}
