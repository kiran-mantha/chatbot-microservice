package com.chatbot.controller;

import com.chatbot.dto.DocumentResponse;
import com.chatbot.service.DocumentIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private static final Logger log = LoggerFactory.getLogger(DocumentController.class);

    private final DocumentIngestionService documentIngestionService;

    public DocumentController(DocumentIngestionService documentIngestionService) {
        this.documentIngestionService = documentIngestionService;
    }

    /**
     * Unified ingestion endpoint. Accepts either a file (multipart) or a URL (form param).
     * Auto-detects content type and routes to the appropriate extractor.
     */
    @PostMapping("/ingest")
    public ResponseEntity<DocumentResponse> ingest(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "url", required = false) String url) {

        if (file != null && !file.isEmpty()) {
            log.info("Received document upload: filename={}", file.getOriginalFilename());
            return ResponseEntity.ok(documentIngestionService.ingest(file));
        }

        if (url != null && !url.isBlank()) {
            log.info("Received document URL: {}", url);
            return ResponseEntity.ok(documentIngestionService.ingestUrl(url));
        }

        throw new IllegalArgumentException("Provide either a 'file' (multipart) or 'url' (string) parameter.");
    }

    @GetMapping("/list")
    public ResponseEntity<List<DocumentResponse>> list() {
        return ResponseEntity.ok(documentIngestionService.list());
    }

    @GetMapping("/{id}")
    public ResponseEntity<DocumentResponse> get(@PathVariable("id") Long id) {
        return ResponseEntity.ok(documentIngestionService.get(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        documentIngestionService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reindex/{id}")
    public ResponseEntity<Void> reindex(@PathVariable("id") Long id) {
        documentIngestionService.reindex(id);
        return ResponseEntity.ok().build();
    }
}
