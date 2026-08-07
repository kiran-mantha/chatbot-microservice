package com.chatbot.extractor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class TextDocumentExtractor implements DocumentExtractor {

    private static final Logger log = LoggerFactory.getLogger(TextDocumentExtractor.class);

    @Override
    public boolean supports(String fileExtension) {
        return "txt".equalsIgnoreCase(fileExtension) || "md".equalsIgnoreCase(fileExtension);
    }

    @Override
    public List<Document> extract(MultipartFile file) {
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.txt";
        try {
            String text = new String(file.getBytes(), StandardCharsets.UTF_8);
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", filename);
            metadata.put("content_type", "text");
            return List.of(new Document(text, metadata));
        } catch (Exception e) {
            log.error("Failed to extract text from file '{}': {}", filename, e.getMessage());
            throw new RuntimeException("Text extraction failed", e);
        }
    }
}
