package com.chatbot.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service("ollamaAiProvider")
public class OllamaAiProvider implements AiProvider {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.ollama.base-url:http://localhost:11434}")
    private String baseUrl;

    @Value("${chatbot.ai.ollama.chat-model:llama3}")
    private String chatModel;

    public OllamaAiProvider(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String generateAnswer(String systemPrompt, String contextDocs, String userQuery) {
        String fullPrompt = systemPrompt + "\n\n--- REFERENCE CONTEXT ---\n" + contextDocs + "\n\nUser Question: " + userQuery;

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", chatModel);
        requestBody.put("prompt", fullPrompt);
        requestBody.put("stream", false);

        try {
            String responseStr = restClient.post()
                    .uri(baseUrl + "/api/generate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            return root.path("response").asText();
        } catch (Exception e) {
            log.error("Failed to generate answer from Ollama: {}", e.getMessage(), e);
            return "Error communicating with Ollama: " + e.getMessage();
        }
    }

    @Override
    public String getProviderName() {
        return "ollama";
    }
}
