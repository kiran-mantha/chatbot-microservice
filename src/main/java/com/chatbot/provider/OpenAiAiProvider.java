package com.chatbot.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Profile("openai")
@Service("openAiAiProvider")
public class OpenAiAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiAiProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.openai.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.openai.chat-model:gpt-3.5-turbo}")
    private String chatModel;

    public OpenAiAiProvider(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String generateAnswer(String systemPrompt, String contextDocs, String userQuery) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return "Error: OPENAI_API_KEY environment variable is not configured.";
        }

        String fullSystemPrompt = systemPrompt + "\n\n--- REFERENCE CONTEXT ---\n" + contextDocs;

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", chatModel);
        requestBody.put("messages", List.of(
                Map.of("role", "system", "content", fullSystemPrompt),
                Map.of("role", "user", "content", userQuery)
        ));

        try {
            String responseStr = restClient.post()
                    .uri("https://api.openai.com/v1/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            return root.path("choices").get(0).path("message").path("content").asText();
        } catch (Exception e) {
            log.error("Failed to generate answer from OpenAI: {}", e.getMessage(), e);
            return "Error communicating with OpenAI: " + e.getMessage();
        }
    }

    @Override
    public String getProviderName() {
        return "openai";
    }
}
