package com.chatbot.provider.gemini;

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
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Google Gemini implementation of {@link ImageVisionProvider}.
 * Active under the "gemini" Spring profile.
 */
@Component
@Profile("gemini")
public class GeminiImageVisionProvider implements ImageVisionProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiImageVisionProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String imagePrompt;

    @Value("${chatbot.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.gemini.vision-model:gemini-2.5-flash}")
    private String visionModel;

    public GeminiImageVisionProvider(ObjectMapper objectMapper,
                                     @Qualifier("imageDescriptionPrompt") String imagePrompt) {
        this(objectMapper, imagePrompt, RestClient.builder()
                .requestFactory(new SimpleClientHttpRequestFactory())
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().remove("Authorization");
                    request.getHeaders().remove("authorization");
                    return execution.execute(request, body);
                })
                .build());
    }

    public GeminiImageVisionProvider(ObjectMapper objectMapper,
                                     String imagePrompt,
                                     RestClient restClient) {
        this.objectMapper = objectMapper;
        this.imagePrompt = imagePrompt;
        this.restClient = restClient;
    }

    @Override
    public String describeImage(byte[] imageBytes, String filename) throws DocumentExtractionException {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new DocumentExtractionException(
                    "Gemini API key not configured for image extraction. Set GEMINI_API_KEY environment variable.");
        }

        String cleanApiKey = apiKey.trim().replaceAll("^\"|\"$", "");
        String mediaType = determineMediaType(filename);
        String base64Data = Base64.getEncoder().encodeToString(imageBytes);

        log.info("Describing image '{}' ({} bytes, type: {}, model: {})",
                filename, imageBytes.length, mediaType, visionModel);

        try {
            String url = String.format("https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s",
                    visionModel, cleanApiKey);

            Map<String, Object> inlineData = Map.of(
                    "mime_type", mediaType,
                    "data", base64Data
            );
            Map<String, Object> imagePart = Map.of("inline_data", inlineData);
            Map<String, Object> textPart = Map.of("text", imagePrompt);

            Map<String, Object> userContent = Map.of(
                    "role", "user",
                    "parts", List.of(imagePart, textPart)
            );

            Map<String, Object> requestBody = Map.of(
                    "contents", List.of(userContent)
            );

            String responseStr = restClient.post()
                    .uri(url)
                    .header("x-goog-api-key", cleanApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            JsonNode textNode = root.path("candidates").get(0)
                    .path("content").path("parts").get(0).path("text");

            String description;
            if (!textNode.isMissingNode()) {
                description = textNode.asText();
            } else {
                log.warn("Gemini vision response missing text for '{}': {}", filename, responseStr);
                throw new DocumentExtractionException("Gemini vision returned no description for: " + filename);
            }

            log.info("Generated {} char description for image '{}' via Gemini model '{}'",
                    description.length(), filename, visionModel);
            return description;

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to describe image '{}' via Gemini vision: {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException(
                    "Failed to describe image via Gemini vision: " + filename + " — " + e.getMessage(), e);
        }
    }

    private String determineMediaType(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "image/jpeg";
        }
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

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public void setVisionModel(String visionModel) {
        this.visionModel = visionModel;
    }
}
