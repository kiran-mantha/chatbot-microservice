package com.chatbot.provider.gemini;

import com.chatbot.extraction.exception.DocumentExtractionException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class GeminiImageVisionProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void describeImage_throwsExceptionWhenApiKeyMissing() {
        GeminiImageVisionProvider provider = new GeminiImageVisionProvider(objectMapper, "Default prompt");
        byte[] dummyBytes = new byte[]{1, 2, 3};

        DocumentExtractionException ex = assertThrows(
                DocumentExtractionException.class,
                () -> provider.describeImage(dummyBytes, "test.png")
        );

        assertTrue(ex.getMessage().contains("GEMINI_API_KEY"));
    }

    @Test
    void describeImage_throwsExceptionWhenApiKeyEmpty() throws Exception {
        GeminiImageVisionProvider provider = new GeminiImageVisionProvider(objectMapper, "Default prompt");
        Field keyField = GeminiImageVisionProvider.class.getDeclaredField("apiKey");
        keyField.setAccessible(true);
        keyField.set(provider, "   ");

        byte[] dummyBytes = new byte[]{1, 2, 3};

        DocumentExtractionException ex = assertThrows(
                DocumentExtractionException.class,
                () -> provider.describeImage(dummyBytes, "test.jpg")
        );

        assertTrue(ex.getMessage().contains("GEMINI_API_KEY"));
    }
}
