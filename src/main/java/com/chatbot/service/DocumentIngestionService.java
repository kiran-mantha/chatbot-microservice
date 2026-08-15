package com.chatbot.service;

import com.chatbot.dto.DocumentResponse;
import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.entity.DocumentEntity;
import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.ContentExtractorRegistry;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.extraction.exception.UnsupportedContentException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.detection.ContentDetector;
import com.chatbot.ingestion.source.FileUploadSource;
import com.chatbot.ingestion.source.IngestionSource;
import com.chatbot.ingestion.source.UrlSource;
import com.chatbot.chunking.ChunkService;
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

    @Value("${chatbot.rag.max-tokens-per-chunk:2048}")
    private int maxTokensPerChunk;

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
        return ingest(file, null);
    }

    /**
     * Ingest from a file upload with an optional custom image description prompt.
     *
     * @param imagePrompt caller-supplied prompt for image/PDF-embedded-image description;
     *                    null or blank uses the application default
     */
    @Transactional
    public DocumentResponse ingest(MultipartFile file, String imagePrompt) {
        return ingest(new FileUploadSource(file), file.getOriginalFilename(), imagePrompt);
    }

    /**
     * Ingest from a URL (web page, GitHub wiki raw, etc.).
     */
    @Transactional
    public DocumentResponse ingestUrl(String url) {
        return ingestUrl(url, null);
    }

    /**
     * Ingest from a URL with an optional custom image description prompt.
     *
     * @param imagePrompt caller-supplied prompt for image/PDF-embedded-image description;
     *                    null or blank uses the application default
     */
    @Transactional
    public DocumentResponse ingestUrl(String url, String imagePrompt) {
        try {
            URI uri = URI.create(url);
            URI rawUri = maybeConvertGitHubWikiUrl(uri);
            UrlSource source = new UrlSource(rawUri, restClient);
            return ingest(source, rawUri.toString(), imagePrompt);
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
    private DocumentResponse ingest(IngestionSource source, String displayName, String imagePrompt) {
        log.info("Starting ingestion pipeline for: '{}' (type: {})",
                displayName, source.getContentType());

        try {
            // 1. Detect content type
            ContentDescriptor descriptor = contentDetector.detect(source);
            log.info("Detected content category: {} for '{}'", descriptor.getCategory(), displayName);

            // 2. Compute hash for dedup BEFORE expensive extraction
            String fileHash = hashService.sha256(source.openStream().readAllBytes());
            Optional<DocumentEntity> existing = documentRepository.findByFileHash(fileHash);
            if (existing.isPresent()) {
                DocumentEntity e = existing.get();
                log.info("Document with hash {} already exists (ID: {}).", fileHash, e.getId());
                return mapToResponse(e, "ALREADY_EXISTS", "Document already indexed.");
            }

            // 3. Resolve extractor
            ContentExtractor extractor = extractorRegistry.resolve(descriptor);

            // 4. Extract raw documents (pass imagePrompt for vision-based extractors)
            List<Document> rawDocuments = extractor.extract(source, imagePrompt);

            // 5. Chunk (structure-aware)
            List<Document> chunks = chunkService.chunk(rawDocuments);
            for (Document chunk : chunks) {
                String chunkHash = hashService.sha256(chunk.getContent().getBytes());
                chunk.getMetadata().put("chunk_hash", chunkHash);
            }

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
                Document chunk = chunks.get(i);
                String chunkHash = (String) chunk.getMetadata().get("chunk_hash");
                chunkEntities.add(DocumentChunkEntity.builder()
                        .documentId(entity.getId())
                        .chunkIndex(i)
                        .content(chunk.getContent())
                        .chunkHash(chunkHash)
                        .sectionTitle((String) chunk.getMetadata().get("section_title"))
                        .elementType((String) chunk.getMetadata().getOrDefault("content_type", "text"))
                        .parentId(chunk.getMetadata().get("parent_id") != null
                                ? Long.parseLong(chunk.getMetadata().get("parent_id").toString()) : null)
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

        String rawPath = path.replace("/wiki/", "/wiki/");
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
                .map(chunk -> {
                    java.util.Map<String, Object> meta = new java.util.HashMap<>();
                    meta.put("source", entity.getFileName());
                    meta.put("chunk_index", chunk.getChunkIndex());
                    meta.put("chunk_hash", chunk.getChunkHash());
                    meta.put("section_title", chunk.getSectionTitle() != null ? chunk.getSectionTitle() : "");
                    meta.put("content_type", chunk.getElementType() != null ? chunk.getElementType() : "text");
                    return new Document(chunk.getContent(), meta);
                })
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
