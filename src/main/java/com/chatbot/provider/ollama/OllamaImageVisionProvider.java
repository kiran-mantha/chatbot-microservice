package com.chatbot.provider.ollama;

import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.provider.ImageVisionProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ollama implementation of {@link ImageVisionProvider} using a vision model such
 * as moondream. Active only under the "ollama" Spring profile.
 */
@Component
@Profile("ollama")
public class OllamaImageVisionProvider implements ImageVisionProvider {

    private static final Logger log = LoggerFactory.getLogger(OllamaImageVisionProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String imagePrompt;

    @Value("${spring.ai.ollama.base-url:http://localhost:11434}")
    private String baseUrl;

    @Value("${chatbot.ai.vision.model:moondream:1.8b}")
    private String visionModel;

    public OllamaImageVisionProvider(RestClient restClient,
                                     ObjectMapper objectMapper,
                                     @Qualifier("imageDescriptionPrompt") String imagePrompt) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.imagePrompt = imagePrompt;
    }

    @Override
    public String describeImage(byte[] imageBytes, String filename) throws DocumentExtractionException {
        return describeImage(imageBytes, filename, null);
    }

    @Override
    public String describeImage(byte[] imageBytes, String filename, String customPrompt)
            throws DocumentExtractionException {
        String effectivePrompt = (customPrompt != null && !customPrompt.isBlank()) ? customPrompt : this.imagePrompt;
        String base64Data = Base64.getEncoder().encodeToString(imageBytes);

        log.info("Describing image '{}' ({} bytes, model: {}, customPrompt: {})",
                filename, imageBytes.length, visionModel, customPrompt != null && !customPrompt.isBlank());

        try {
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", visionModel);
            requestBody.put("prompt", effectivePrompt);
            requestBody.put("images", List.of(base64Data));
            requestBody.put("stream", false);

            String responseStr = restClient.post()
                    .uri(baseUrl + "/api/generate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            String description = root.path("response").asText();

            if (description == null || description.isBlank()) {
                log.warn("Ollama vision returned empty description for '{}'", filename);
                throw new DocumentExtractionException("Ollama vision returned no description for: " + filename);
            }

            log.info("Generated {} char description for image '{}' via {}", description.length(), filename, visionModel);
            return description;

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to describe image '{}' via Ollama vision: {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException(
                    "Failed to describe image via Ollama vision: " + filename + " — " + e.getMessage(), e);
        }
    }
}
