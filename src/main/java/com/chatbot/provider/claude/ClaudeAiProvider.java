package com.chatbot.provider.claude;

import com.chatbot.provider.AiProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Profile("claude")
@Service("claudeAiProvider")
public class ClaudeAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(ClaudeAiProvider.class);

    private static final String CLAUDE_API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final int MAX_TOKENS = 4096;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.claude.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.claude.chat-model:claude-sonnet-4-20250514}")
    private String chatModel;

    public ClaudeAiProvider(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String generateAnswer(String systemPrompt, String contextDocs, String userQuery) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return "Error: CLAUDE_API_KEY environment variable is not configured.";
        }

        String fullSystemPrompt = systemPrompt + "\n\n--- REFERENCE CONTEXT ---\n" + contextDocs;

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", chatModel);
        requestBody.put("max_tokens", MAX_TOKENS);
        requestBody.put("system", fullSystemPrompt);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", userQuery)
        ));

        try {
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

            if (!textNode.isMissingNode()) {
                return textNode.asText();
            } else {
                log.warn("Claude response missing text content: {}", responseStr);
                return "I received an unexpected empty response from Claude.";
            }
        } catch (Exception e) {
            log.error("Failed to generate answer from Claude: {}", e.getMessage(), e);
            return "Error communicating with Claude: " + e.getMessage();
        }
    }

    @Override
    public String getProviderName() {
        return "claude";
    }
}
