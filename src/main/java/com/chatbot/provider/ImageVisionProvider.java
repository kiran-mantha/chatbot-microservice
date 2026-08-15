package com.chatbot.provider;

import com.chatbot.extraction.exception.DocumentExtractionException;

/**
 * Strategy for generating text descriptions from image bytes using the
 * profile-active vision model (Claude Sonnet or Ollama moondream).
 * Used by both standalone image ingestion and PDF embedded-image extraction.
 */
public interface ImageVisionProvider {

    /**
     * Describe the given image bytes using the default application image prompt.
     *
     * @param imageBytes raw image bytes (PNG/JPEG/etc.)
     * @param filename   source filename for logging/diagnostics
     * @return text description of the image
     * @throws DocumentExtractionException if the vision provider cannot produce a description
     */
    String describeImage(byte[] imageBytes, String filename) throws DocumentExtractionException;

    /**
     * Describe the given image bytes using a custom prompt.
     * If {@code customPrompt} is null or blank the provider falls back to its
     * configured default image description prompt.
     *
     * @param imageBytes   raw image bytes (PNG/JPEG/etc.)
     * @param filename     source filename for logging/diagnostics
     * @param customPrompt caller-supplied prompt, or null/blank to use the default
     * @return text description of the image
     * @throws DocumentExtractionException if the vision provider cannot produce a description
     */
    default String describeImage(byte[] imageBytes, String filename, String customPrompt)
            throws DocumentExtractionException {
        return describeImage(imageBytes, filename);
    }
}