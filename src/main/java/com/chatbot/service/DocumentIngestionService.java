package com.chatbot.service;

import com.chatbot.dto.DocumentResponse;
import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.entity.DocumentEntity;
import com.chatbot.extraction.*;
import com.chatbot.ingestion.*;
import com.chatbot.repository.DocumentChunkRepository;
import com.chatbot.repository.DocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Unified ingestion entry point. Accepts either a file upload or a URL, detects
 * content type, selects the appropriate extractor, then chunks and embeds.
 */
@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final HashService hashService;
    private final ContentExtractorRegistry extractorRegistry;
    private final ContentDetector contentDetector;
    private final ChunkService chunkService;
    private final EmbeddingService embeddingService;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final RestClient restClient;

    @Value("${chatbot.rag.chunk-size:500}")
    private int chunkSize;

    public DocumentIngestionService(HashService hashService,
                                     ContentExtractorRegistry extractorRegistry,
                                     ContentDetector contentDetector,
                                     ChunkService chunkService,
                                     EmbeddingService embeddingService,
                                     DocumentRepository documentRepository,
                                     DocumentChunkRepository documentChunkRepository,
                                     RestClient restClient) {
        this.hashService = hashService;
        this.extractorRegistry = extractorRegistry;
        this.contentDetector = contentDetector;
        this.chunkService = chunkService;
        this.embeddingService = embeddingService;
        this.documentRepository = documentRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.restClient = restClient;
    }

    /**
     * Ingest from a file upload.
     */
    @Transactional
    public DocumentResponse ingest(MultipartFile file) {
        return ingest(new FileUploadSource(file), file.getOriginalFilename());
    }

    /**
     * Ingest from a URL (web page, GitHub wiki raw, etc.).
     */
    @Transactional
    public DocumentResponse ingestUrl(String url) {
        try {
            URI uri = URI.create(url);
            URI rawUri = maybeConvertGitHubWikiUrl(uri);
            UrlSource source = new UrlSource(rawUri, restClient);
            return ingest(source, rawUri.toString());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to ingest URL '{}': {}", url, e.getMessage(), e);
            throw new IllegalArgumentException("Failed to fetch URL: " + url + " — " + e.getMessage(), e);
        }
    }

    /**
     * Core ingest pipeline: detect → extract → chunk → embed → persist.
     */
    private DocumentResponse ingest(IngestionSource source, String displayName) {
        log.info("Starting ingestion pipeline for: '{}' (type: {})",
                displayName, source.getContentType());

        try {
            // 1. Detect content type
            ContentDescriptor descriptor = contentDetector.detect(source);
            log.info("Detected content category: {} for '{}'", descriptor.getCategory(), displayName);

            // 2. Resolve extractor
            ContentExtractor extractor = extractorRegistry.resolve(descriptor);

            // 3. Extract raw documents
            List<Document> rawDocuments = extractor.extract(source);

            // 4. Compute hash for dedup
            String fileHash = hashService.sha256(source.openStream().readAllBytes());
            Optional<DocumentEntity> existing = documentRepository.findByFileHash(fileHash);
            if (existing.isPresent()) {
                DocumentEntity e = existing.get();
                log.info("Document with hash {} already exists (ID: {}).", fileHash, e.getId());
                return mapToResponse(e, "SUCCESS", "Document already indexed.");
            }

            // 5. Chunk
            List<Document> chunks = chunkService.chunk(rawDocuments);

            // 6. Persist metadata
            DocumentEntity entity = DocumentEntity.builder()
                    .fileName(displayName)
                    .fileType(descriptor.getExtension())
                    .fileHash(fileHash)
                    .fileSize(source.getSizeBytes())
                    .totalChunks(chunks.size())
                    .status("INGESTING")
                    .build();
            entity = documentRepository.save(entity);

            // 7. Embed and store vectors
            embeddingService.store(entity.getId(), chunks);

            // 8. Persist chunk records
            List<DocumentChunkEntity> chunkEntities = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                String chunkHash = hashService.sha256(chunks.get(i).getContent().getBytes());
                chunkEntities.add(DocumentChunkEntity.builder()
                        .documentId(entity.getId())
                        .chunkIndex(i)
                        .content(chunks.get(i).getContent())
                        .chunkHash(chunkHash)
                        .build());
            }
            documentChunkRepository.saveAll(chunkEntities);

            entity.setStatus("COMPLETED");
            entity = documentRepository.save(entity);

            log.info("Successfully ingested '{}' (ID: {}, Chunks: {})", displayName, entity.getId(), chunks.size());
            return mapToResponse(entity, "SUCCESS", "Document successfully ingested and embedded.");

        } catch (UnsupportedContentException | DocumentExtractionException e) {
            log.error("Ingestion failed for '{}': {}", displayName, e.getMessage(), e);
            throw new IllegalArgumentException(e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Ingestion failed for '{}': {}", displayName, e.getMessage(), e);
            throw new IllegalArgumentException("Ingestion error: " + e.getMessage(), e);
        }
    }

    /**
     * Convert a GitHub wiki page URL to its raw content URL.
     * e.g. https://github.com/owner/repo/wiki/Page-Name
     *  → https://raw.githubusercontent.com/wiki/owner/repo/Page-Name.md
     */
    private URI maybeConvertGitHubWikiUrl(URI uri) {
        String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
        String path = uri.getPath() != null ? uri.getPath() : "";

        boolean isGitHubWiki = (host.equals("github.com") || host.equals("www.github.com"))
                && path.contains("/wiki/");

        if (!isGitHubWiki) {
            return uri;
        }

        // Extract /wiki/{page} and build raw URL
        String rawPath = path.replace("/wiki/", "/wiki/");  // keep same path structure
        String rawUrl = "https://raw.githubusercontent.com" + rawPath + ".md";
        log.debug("Converted GitHub wiki URL: {} → {}", uri, rawUrl);
        return URI.create(rawUrl);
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
}
