package com.chatbot.provider.gemini;

import com.chatbot.service.GeminiEmbeddingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
class GeminiLiveIntegrationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private String apiKey;

    @BeforeEach
    void setUp() {
        apiKey = System.getenv("GEMINI_API_KEY");
        assertNotNull(apiKey, "GEMINI_API_KEY environment variable is required for live tests");
    }

    private void injectField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void testGeminiEmbeddingModel() throws Exception {
        System.out.println("\n--- [1/3] Testing Gemini Embedding Model ---");
        GeminiEmbeddingService embeddingService = new GeminiEmbeddingService(objectMapper);
        injectField(embeddingService, "apiKey", apiKey);
        injectField(embeddingService, "embeddingModel", "gemini-embedding-001");

        String sampleText = "Retrieval Augmented Generation (RAG) combines semantic vector search with LLMs.";
        List<Double> vector = embeddingService.embed(sampleText);

        System.out.println("Generated Embedding Vector Size: " + (vector != null ? vector.size() : "null"));
        assertNotNull(vector, "Embedding vector must not be null");
        assertFalse(vector.isEmpty(), "Embedding vector must not be empty");
        assertEquals(768, vector.size(), "Embedding vector should have 768 dimensions");
        System.out.println("First 5 vector values: " + vector.subList(0, Math.min(5, vector.size())));
        System.out.println("SUCCESS: Gemini Embedding model generated valid embeddings.");
    }

    @Test
    void testGeminiVisionModel() throws Exception {
        System.out.println("\n--- [2/3] Testing Gemini Vision Model ---");
        // Create an image with text for the vision model to analyze
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        BufferedImage img = new BufferedImage(300, 150, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = img.createGraphics();
        g2d.setColor(new Color(24, 75, 140));
        g2d.fillRect(0, 0, 300, 150);
        g2d.setColor(Color.WHITE);
        g2d.setFont(new Font("SansSerif", Font.BOLD, 20));
        g2d.drawString("Chatbot System v1.0", 30, 80);
        g2d.dispose();
        ImageIO.write(img, "png", baos);
        byte[] imageBytes = baos.toByteArray();

        GeminiImageVisionProvider visionProvider = new GeminiImageVisionProvider(
                objectMapper,
                "Describe what is depicted in this image, including any text and visual layout."
        );
        injectField(visionProvider, "apiKey", apiKey);
        injectField(visionProvider, "visionModel", "gemini-2.5-flash");

        String description = visionProvider.describeImage(imageBytes, "system_architecture_badge.png");

        System.out.println("Gemini Vision Output:\n" + description);
        assertNotNull(description, "Vision description must not be null");
        assertFalse(description.isBlank(), "Vision description must not be blank");
        System.out.println("SUCCESS: Gemini Vision model successfully analyzed and described the image.");
    }

    @Test
    void testGeminiChatModel() throws Exception {
        System.out.println("\n--- [3/3] Testing Gemini Chat Model ---");
        GeminiAiProvider chatProvider = new GeminiAiProvider(objectMapper);
        injectField(chatProvider, "apiKey", apiKey);
        injectField(chatProvider, "chatModel", "gemini-2.5-flash");

        String systemPrompt = "You are an AI microservice assistant. Answer strictly based on the provided context.";
        String context = "Document 1: The Chatbot Microservice uses PGVector for vector storage and supports Gemini 2.5 Flash and Claude 3.5 Sonnet.";
        String query = "What vector storage and Gemini model does the Chatbot Microservice use?";

        String answer = chatProvider.generateAnswer(systemPrompt, context, query);

        System.out.println("Gemini Chat Output:\n" + answer);
        assertNotNull(answer, "Chat answer must not be null");
        assertFalse(answer.isBlank(), "Chat answer must not be blank");
        assertTrue(answer.toLowerCase().contains("pgvector"), "Answer should reference PGVector from context");
        System.out.println("SUCCESS: Gemini Chat model answered query based on RAG context.");
    }
}
