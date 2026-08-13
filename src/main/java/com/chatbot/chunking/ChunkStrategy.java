package com.chatbot.chunking;

import org.springframework.ai.document.Document;

import java.util.List;

/**
 * Strategy interface for splitting a single extracted {@link Document} into
 * one or more chunks suitable for embedding and retrieval.
 * <p>
 * Implementations are registered as Spring beans and selected by
 * {@link ChunkService} based on the document's {@code content_type} metadata.
 */
public interface ChunkStrategy {

    /**
     * Whether this strategy can handle the given document.
     *
     * @param document raw extracted document
     * @return true if this strategy applies
     */
    boolean supports(Document document);

    /**
     * Split the document into one or more context-preserving chunks.
     * Each chunk must carry forward all relevant metadata from the parent
     * and add {@code chunk_index}, {@code section_title}, and {@code element_type}.
     *
     * @param document the document to split
     * @return ordered list of chunks; never null or empty
     */
    List<Document> chunk(Document document);
}
