package com.chatbot.ingestion.source;

import java.io.InputStream;
import java.net.URI;
import java.util.Optional;

/**
 * Abstraction over where content originates. Implementations normalize file uploads,
 * HTTP URLs, and (future) authenticated API sources into a single access contract
 * so extractors never care how the bytes were obtained.
 */
public interface IngestionSource {

    /**
     * MIME content type if known (e.g. "application/pdf", "text/markdown"), else empty.
     */
    String getContentType();

    /**
     * Original file name or URL-derived slug. Always non-null.
     */
    String getFileName();

    /**
     * Open a stream over the raw content bytes. Caller is responsible for closing.
     */
    InputStream openStream() throws Exception;

    /**
     * Source URI when content was fetched from a URL; empty for direct file uploads.
     */
    Optional<URI> getSourceUri();

    /**
     * Approximate size in bytes if known, else -1.
     */
    long getSizeBytes();

    /**
     * True when this source represents a URL rather than a direct upload.
     */
    default boolean isUrlSource() {
        return getSourceUri().isPresent();
    }
}
