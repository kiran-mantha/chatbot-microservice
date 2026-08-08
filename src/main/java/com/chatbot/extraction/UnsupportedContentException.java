package com.chatbot.extraction;

/**
 * Thrown when no {@link ContentExtractor} can handle a given content type.
 */
public class UnsupportedContentException extends RuntimeException {

    public UnsupportedContentException(String message) {
        super(message);
    }
}
