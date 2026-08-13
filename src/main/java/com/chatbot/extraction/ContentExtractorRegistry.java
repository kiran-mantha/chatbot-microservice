package com.chatbot.extraction;

import com.chatbot.extraction.exception.UnsupportedContentException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Selects the appropriate {@link ContentExtractor} for a given {@link ContentDescriptor}.
 * Iterates registered extractors in priority order (PDF → CSV → GITHUB_WIKI → HTML → TEXT).
 */
@Component
public class ContentExtractorRegistry {

    private static final Logger log = LoggerFactory.getLogger(ContentExtractorRegistry.class);

    private final List<ContentExtractor> extractors;

    public ContentExtractorRegistry(List<ContentExtractor> extractors) {
        this.extractors = extractors;
    }

    /**
     * Find an extractor that supports the given descriptor.
     *
     * @throws UnsupportedContentException if no extractor matches
     */
    public ContentExtractor resolve(ContentDescriptor descriptor) throws UnsupportedContentException {
        return extractors.stream()
                .filter(e -> e.supports(descriptor))
                .findFirst()
                .orElseThrow(() -> new UnsupportedContentException(
                        "Unsupported content type: " + descriptor.getCategory()
                                + " (extension: " + descriptor.getExtension() + ")"));
    }
}
