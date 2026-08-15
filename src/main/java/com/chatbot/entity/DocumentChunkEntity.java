package com.chatbot.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Persists a single document chunk including structural metadata for
 * relationship-aware retrieval and context expansion.
 *
 * <p>New structural fields added for RAG pipeline upgrade:
 * <ul>
 *   <li>{@code section_title}  — heading of the section this chunk belongs to</li>
 *   <li>{@code element_type}   — content category: text, table, csv_table, image_description, heading</li>
 *   <li>{@code parent_id}      — FK to the root section chunk when this is an overflow sub-chunk</li>
 *   <li>{@code prev_chunk_id}  — preceding chunk (same document) for context expansion</li>
 *   <li>{@code next_chunk_id}  — following chunk (same document) for context expansion</li>
 * </ul>
 */
@Entity
@Table(name = "document_chunks", indexes = {
        @Index(name = "idx_chunk_document_id", columnList = "document_id"),
        @Index(name = "idx_chunk_section", columnList = "document_id, section_title"),
        @Index(name = "idx_chunk_element_type", columnList = "element_type")
})
public class DocumentChunkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(name = "chunk_index", nullable = false)
    private Integer chunkIndex;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "chunk_hash", length = 64)
    private String chunkHash;

    /** Heading text of the section this chunk belongs to. May be empty for preamble content. */
    @Column(name = "section_title", length = 512)
    private String sectionTitle;

    /**
     * Content category: {@code text}, {@code table}, {@code csv_table},
     * {@code image_description}, {@code heading}.
     */
    @Column(name = "element_type", length = 50)
    private String elementType;

    /**
     * ID of the root section chunk when this is an overflow sub-chunk.
     * Null for top-level section chunks.
     */
    @Column(name = "parent_id")
    private Long parentId;

    /**
     * Chunk ID of the preceding chunk in the same document.
     * Used for context expansion (fetch surrounding context at retrieval time).
     */
    @Column(name = "prev_chunk_id")
    private Long prevChunkId;

    /**
     * Chunk ID of the following chunk in the same document.
     * Used for context expansion.
     */
    @Column(name = "next_chunk_id")
    private Long nextChunkId;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss'Z'", timezone = "UTC")
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public DocumentChunkEntity() {}

    // Full constructor
    public DocumentChunkEntity(Long id, Long documentId, Integer chunkIndex, String content,
                                String chunkHash, String sectionTitle, String elementType,
                                Long parentId, Long prevChunkId, Long nextChunkId,
                                LocalDateTime createdAt) {
        this.id = id;
        this.documentId = documentId;
        this.chunkIndex = chunkIndex;
        this.content = content;
        this.chunkHash = chunkHash;
        this.sectionTitle = sectionTitle;
        this.elementType = elementType;
        this.parentId = parentId;
        this.prevChunkId = prevChunkId;
        this.nextChunkId = nextChunkId;
        this.createdAt = createdAt;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private Long id;
        private Long documentId;
        private Integer chunkIndex;
        private String content;
        private String chunkHash;
        private String sectionTitle;
        private String elementType;
        private Long parentId;
        private Long prevChunkId;
        private Long nextChunkId;
        private LocalDateTime createdAt;

        public Builder id(Long id) { this.id = id; return this; }
        public Builder documentId(Long documentId) { this.documentId = documentId; return this; }
        public Builder chunkIndex(Integer chunkIndex) { this.chunkIndex = chunkIndex; return this; }
        public Builder content(String content) { this.content = content; return this; }
        public Builder chunkHash(String chunkHash) { this.chunkHash = chunkHash; return this; }
        public Builder sectionTitle(String sectionTitle) { this.sectionTitle = sectionTitle; return this; }
        public Builder elementType(String elementType) { this.elementType = elementType; return this; }
        public Builder parentId(Long parentId) { this.parentId = parentId; return this; }
        public Builder prevChunkId(Long prevChunkId) { this.prevChunkId = prevChunkId; return this; }
        public Builder nextChunkId(Long nextChunkId) { this.nextChunkId = nextChunkId; return this; }
        public Builder createdAt(LocalDateTime createdAt) { this.createdAt = createdAt; return this; }

        public DocumentChunkEntity build() {
            return new DocumentChunkEntity(id, documentId, chunkIndex, content, chunkHash,
                    sectionTitle, elementType, parentId, prevChunkId, nextChunkId, createdAt);
        }
    }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    // Getters & Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getDocumentId() { return documentId; }
    public void setDocumentId(Long documentId) { this.documentId = documentId; }
    public Integer getChunkIndex() { return chunkIndex; }
    public void setChunkIndex(Integer chunkIndex) { this.chunkIndex = chunkIndex; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getChunkHash() { return chunkHash; }
    public void setChunkHash(String chunkHash) { this.chunkHash = chunkHash; }
    public String getSectionTitle() { return sectionTitle; }
    public void setSectionTitle(String sectionTitle) { this.sectionTitle = sectionTitle; }
    public String getElementType() { return elementType; }
    public void setElementType(String elementType) { this.elementType = elementType; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public Long getPrevChunkId() { return prevChunkId; }
    public void setPrevChunkId(Long prevChunkId) { this.prevChunkId = prevChunkId; }
    public Long getNextChunkId() { return nextChunkId; }
    public void setNextChunkId(Long nextChunkId) { this.nextChunkId = nextChunkId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
