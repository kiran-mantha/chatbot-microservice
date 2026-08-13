package com.chatbot.provider.gemini;

import com.chatbot.provider.AiProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Profile("gemini")
@Service("geminiAiProvider")
public class GeminiAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiAiProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.gemini.chat-model:gemini-2.5-flash}")
    private String chatModel;

    public GeminiAiProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder()
                .requestFactory(new SimpleClientHttpRequestFactory())
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().remove("Authorization");
                    request.getHeaders().remove("authorization");
                    return execution.execute(request, body);
                })
                .build();
    }

    @Override
    public String generateAnswer(String systemPrompt, String contextDocs, String userQuery) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            log.error("GEMINI_API_KEY is not configured!");
            return "Error: GEMINI_API_KEY environment variable is not set. Please provide a valid Gemini API key.";
        }

        String cleanApiKey = apiKey.trim().replaceAll("^\"|\"$", "");
        String url = String.format("https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s",
                chatModel, cleanApiKey);

        String fullSystemPrompt = systemPrompt + "\n\n--- REFERENCE KNOWLEDGE BASE CONTEXT ---\n" + contextDocs;

        Map<String, Object> requestBody = new HashMap<>();
        Map<String, Object> systemPart = Map.of("text", fullSystemPrompt);
        Map<String, Object> systemInstruction = Map.of("parts", List.of(systemPart));
        requestBody.put("system_instruction", systemInstruction);

        Map<String, Object> userPart = Map.of("text", userQuery);
        Map<String, Object> userContent = Map.of("role", "user", "parts", List.of(userPart));
        requestBody.put("contents", List.of(userContent));

        try {
            log.info("Sending RAG prompt query to Google Gemini ({})", chatModel);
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

            if (!textNode.isMissingNode()) {
                return textNode.asText();
            } else {
                log.warn("Gemini response missing text part: {}", responseStr);
                return "I received an unexpected empty response from Gemini.";
            }
        } catch (Exception e) {
            log.error("Failed to generate answer from Gemini API: {}", e.getMessage(), e);
            return "An error occurred while communicating with Google Gemini AI: " + e.getMessage();
        }
    }

    @Override
    public String getProviderName() {
        return "gemini";
    }
}
