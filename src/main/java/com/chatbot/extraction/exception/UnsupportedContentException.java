package com.chatbot.extraction.exception;

/**
 * Thrown when no content extractor can handle a given content type.
 */
public class UnsupportedContentException extends RuntimeException {

    public UnsupportedContentException(String message) {
        super(message);
    }
}
