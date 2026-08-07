package com.chatbot.service;

import com.chatbot.dto.DocumentResponse;
import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.entity.DocumentEntity;
import com.chatbot.extractor.DocumentExtractor;
import com.chatbot.repository.DocumentChunkRepository;
import com.chatbot.repository.DocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final HashService hashService;
    private final List<DocumentExtractor> extractors;
    private final ChunkService chunkService;
    private final EmbeddingService embeddingService;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository documentChunkRepository;

    public DocumentIngestionService(HashService hashService,
                                     List<DocumentExtractor> extractors,
                                     ChunkService chunkService,
                                     EmbeddingService embeddingService,
                                     DocumentRepository documentRepository,
                                     DocumentChunkRepository documentChunkRepository) {
        this.hashService = hashService;
        this.extractors = extractors;
        this.chunkService = chunkService;
        this.embeddingService = embeddingService;
        this.documentRepository = documentRepository;
        this.documentChunkRepository = documentChunkRepository;
    }

    @Transactional
    public DocumentResponse ingest(MultipartFile file) {
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "file";
        String fileExtension = getFileExtension(originalFilename);
        log.info("Starting ingestion pipeline for file: '{}' ({})", originalFilename, fileExtension);

        try {
            String fileHash = hashService.sha256(file);

            Optional<DocumentEntity> existingOpt = documentRepository.findByFileHash(fileHash);
            if (existingOpt.isPresent()) {
                DocumentEntity existing = existingOpt.get();
                log.info("Document with hash {} already exists (ID: {}).", fileHash, existing.getId());
                return mapToResponse(existing, "SUCCESS", "Document already indexed.");
            }

            DocumentExtractor extractor = extractors.stream()
                    .filter(e -> e.supports(fileExtension))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unsupported file type: " + fileExtension));

            List<Document> rawDocuments = extractor.extract(file);
            List<Document> chunks = chunkService.chunk(rawDocuments);

            DocumentEntity entity = DocumentEntity.builder()
                    .fileName(originalFilename)
                    .fileType(fileExtension)
                    .fileHash(fileHash)
                    .fileSize(file.getSize())
                    .totalChunks(chunks.size())
                    .status("INGESTING")
                    .build();
            entity = documentRepository.save(entity);

            embeddingService.store(entity.getId(), chunks);

            List<DocumentChunkEntity> chunkEntities = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                Document chunk = chunks.get(i);
                String chunkHash = hashService.sha256(chunk.getContent().getBytes());
                chunkEntities.add(DocumentChunkEntity.builder()
                        .documentId(entity.getId())
                        .chunkIndex(i)
                        .content(chunk.getContent())
                        .chunkHash(chunkHash)
                        .build());
            }
            documentChunkRepository.saveAll(chunkEntities);

            entity.setStatus("COMPLETED");
            entity = documentRepository.save(entity);

            log.info("Successfully ingested document '{}' (ID: {}, Chunks: {})", originalFilename, entity.getId(), chunks.size());
            return mapToResponse(entity, "SUCCESS", "Document successfully ingested and embedded.");

        } catch (Exception e) {
            log.error("Failed ingestion for document '{}': {}", originalFilename, e.getMessage(), e);
            return DocumentResponse.builder()
                    .fileName(originalFilename)
                    .fileType(fileExtension)
                    .fileSize(file.getSize())
                    .totalChunksCreated(0)
                    .status("FAILED")
                    .message("Ingestion error: " + e.getMessage())
                    .build();
        }
    }

    public List<DocumentResponse> ingest(List<MultipartFile> files) {
        List<DocumentResponse> responses = new ArrayList<>();
        if (files == null || files.isEmpty()) return responses;

        for (MultipartFile file : files) {
            responses.add(ingest(file));
        }
        return responses;
    }

    public DocumentResponse get(Long id) {
        DocumentEntity entity = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found with ID: " + id));
        return mapToResponse(entity, "SUCCESS", "Document metadata fetched.");
    }

    public List<DocumentResponse> list() {
        return documentRepository.findAll().stream()
                .map(entity -> mapToResponse(entity, "SUCCESS", "OK"))
                .toList();
    }

    @Transactional
    public void delete(Long id) {
        log.info("Deleting document and vector embeddings for ID: {}", id);
        DocumentEntity entity = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found with ID: " + id));

        embeddingService.delete(id);
        documentChunkRepository.deleteByDocumentId(id);
        documentRepository.delete(entity);
        log.info("Successfully deleted document ID: {}", id);
    }

    @Transactional
    public void reindex(Long id) {
        log.info("Reindexing vector embeddings for document ID: {}", id);
        DocumentEntity entity = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found with ID: " + id));

        List<DocumentChunkEntity> chunkEntities = documentChunkRepository.findByDocumentId(id);
        if (chunkEntities.isEmpty()) {
            throw new IllegalStateException("No stored chunks found for document ID: " + id);
        }

        embeddingService.delete(id);

        List<Document> docsToEmbed = chunkEntities.stream()
                .map(chunk -> new Document(chunk.getContent()))
                .toList();

        embeddingService.store(id, docsToEmbed);
        entity.setStatus("COMPLETED");
        documentRepository.save(entity);
        log.info("Successfully reindexed document ID: {}", id);
    }

    private DocumentResponse mapToResponse(DocumentEntity entity, String status, String message) {
        return DocumentResponse.builder()
                .id(entity.getId())
                .fileName(entity.getFileName())
                .fileType(entity.getFileType())
                .fileHash(entity.getFileHash())
                .fileSize(entity.getFileSize())
                .totalChunksCreated(entity.getTotalChunks())
                .status(status != null ? status : entity.getStatus())
                .message(message)
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private String getFileExtension(String filename) {
        int dotIndex = filename.lastIndexOf('.');
        return dotIndex == -1 ? "" : filename.substring(dotIndex + 1).toLowerCase();
    }
}
