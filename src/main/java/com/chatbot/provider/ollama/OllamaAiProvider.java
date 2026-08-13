package com.chatbot.provider.ollama;

import com.chatbot.provider.AiProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.Map;

@Primary
@Profile({"ollama", "default"})
@Service("ollamaAiProvider")
public class OllamaAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(OllamaAiProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.ollama.base-url:${OLLAMA_BASE_URL:http://localhost:11434}}")
    private String baseUrl;

    @Value("${spring.ai.ollama.chat.options.model:${OLLAMA_CHAT_MODEL:mistral}}")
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
            log.info("Sending RAG prompt to Ollama ({}) at {}", chatModel, baseUrl);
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
