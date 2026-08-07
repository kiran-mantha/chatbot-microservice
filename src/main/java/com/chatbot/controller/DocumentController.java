package com.chatbot.controller;

import com.chatbot.dto.DocumentResponse;
import com.chatbot.service.DocumentIngestionService;
import jakarta.validation.constraints.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<DocumentResponse> uploadDocument(
            @RequestParam("file") @NotNull MultipartFile file) {
        log.info("Received document upload request: filename={}", file.getOriginalFilename());
        DocumentResponse response = documentIngestionService.ingest(file);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping(
            value = "/upload/bulk",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<List<DocumentResponse>> uploadDocuments(
            @RequestParam("files") List<MultipartFile> files) {
        log.info("Received bulk upload request for {} files", files != null ? files.size() : 0);
        List<DocumentResponse> response = documentIngestionService.ingest(files);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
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
