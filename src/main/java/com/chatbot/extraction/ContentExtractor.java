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
     * Extract one or more documents from the given source.
     *
     * @param source the normalized content source (file upload or URL)
     * @return list of documents with metadata; never null
     * @throws DocumentExtractionException on unrecoverable failure
     */
    List<Document> extract(IngestionSource source) throws DocumentExtractionException;

    /**
     * Whether this extractor can handle the given content descriptor.
     */
    boolean supports(ContentDescriptor descriptor);
}
