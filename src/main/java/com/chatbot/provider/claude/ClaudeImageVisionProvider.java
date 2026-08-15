package com.chatbot.provider.claude;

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
 * Claude (Anthropic Messages API) implementation of {@link ImageVisionProvider}.
 * Active only under the "claude" Spring profile.
 */
@Component
@Profile("claude")
public class ClaudeImageVisionProvider implements ImageVisionProvider {

    private static final Logger log = LoggerFactory.getLogger(ClaudeImageVisionProvider.class);

    private static final String CLAUDE_API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final int MAX_TOKENS = 1024;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String imagePrompt;

    @Value("${chatbot.ai.claude.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.claude.vision-model:claude-sonnet-4-6}")
    private String visionModel;

    public ClaudeImageVisionProvider(RestClient restClient,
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
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new DocumentExtractionException(
                    "Claude API key not configured for image extraction. Set API_KEY environment variable.");
        }

        String effectivePrompt = (customPrompt != null && !customPrompt.isBlank()) ? customPrompt : this.imagePrompt;

        String mediaType = determineMediaType(filename);
        String base64Data = Base64.getEncoder().encodeToString(imageBytes);

        log.info("Describing image '{}' ({} bytes, type: {}, model: {}, customPrompt: {})",
                filename, imageBytes.length, mediaType, visionModel, customPrompt != null && !customPrompt.isBlank());

        try {
            Map<String, Object> imageSource = new HashMap<>();
            imageSource.put("type", "base64");
            imageSource.put("media_type", mediaType);
            imageSource.put("data", base64Data);

            Map<String, Object> imageContent = new HashMap<>();
            imageContent.put("type", "image");
            imageContent.put("source", imageSource);

            Map<String, Object> textContent = new HashMap<>();
            textContent.put("type", "text");
            textContent.put("text", effectivePrompt);

            Map<String, Object> userMessage = new HashMap<>();
            userMessage.put("role", "user");
            userMessage.put("content", List.of(imageContent, textContent));

            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", visionModel);
            requestBody.put("max_tokens", MAX_TOKENS);
            requestBody.put("messages", List.of(userMessage));

            String responseStr = restClient.post()
                    .uri(CLAUDE_API_URL)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            JsonNode textNode = root.path("content").get(0).path("text");

            String description;
            if (!textNode.isMissingNode()) {
                description = textNode.asText();
            } else {
                log.warn("Claude vision response missing text for '{}': {}", filename, responseStr);
                throw new DocumentExtractionException("Claude vision returned no description for: " + filename);
            }

            log.info("Generated {} char description for image '{}'", description.length(), filename);
            return description;

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to describe image '{}' via Claude vision: {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException(
                    "Failed to describe image via Claude vision: " + filename + " — " + e.getMessage(), e);
        }
    }

    private String determineMediaType(String filename) {
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
        return switch (ext) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "webp" -> "image/webp";
            case "tiff", "tif" -> "image/tiff";
            case "svg" -> "image/svg+xml";
            default -> {
                log.warn("Unknown image extension '{}', defaulting to image/jpeg", ext);
                yield "image/jpeg";
            }
        };
    }
}
