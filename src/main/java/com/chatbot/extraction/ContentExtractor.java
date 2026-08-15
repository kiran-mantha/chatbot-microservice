package com.chatbot.extraction;

import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import org.springframework.ai.document.Document;

import java.util.List;

/**
 * Strategy for extracting {@link Document}s from an {@link IngestionSource}.
 * <p>
 * Extractors are registered as Spring beans and selected at runtime by
 * {@link ContentExtractorRegistry} based on the source's {@link ContentDescriptor}.
 */
public interface ContentExtractor {

    /**
     * Extract one or more documents from the given source using the default image prompt.
     *
     * @param source the normalized content source (file upload or URL)
     * @return list of documents with metadata; never null
     * @throws DocumentExtractionException on unrecoverable failure
     */
    List<Document> extract(IngestionSource source) throws DocumentExtractionException;

    /**
     * Extract one or more documents from the given source.
     * If {@code imagePrompt} is non-null and non-blank it will be forwarded to the vision
     * provider for image/PDF-embedded-image description; extractors that do not use a
     * vision provider will ignore it.
     *
     * @param source      the normalized content source (file upload or URL)
     * @param imagePrompt caller-supplied image description prompt, or null/blank for default
     * @return list of documents with metadata; never null
     * @throws DocumentExtractionException on unrecoverable failure
     */
    default List<Document> extract(IngestionSource source, String imagePrompt) throws DocumentExtractionException {
        return extract(source);
    }

    /**
     * Whether this extractor can handle the given content descriptor.
     */
    boolean supports(ContentDescriptor descriptor);
}

