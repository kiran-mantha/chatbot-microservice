package com.chatbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service("geminiEmbeddingService")
public class GeminiEmbeddingService implements EmbeddingService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.gemini.embedding-model:text-embedding-004}")
    private String embeddingModel;

    public GeminiEmbeddingService(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<Float> generateEmbedding(String text) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            log.warn("GEMINI_API_KEY is missing! Cannot call Gemini Embedding API. Returning dummy embeddings for testing.");
            return createFallbackVector(768);
        }

        String url = String.format("https://generativelanguage.googleapis.com/v1beta/models/%s:embedContent?key=%s", 
                embeddingModel, apiKey);

        Map<String, Object> requestBody = new HashMap<>();

        // gemini-embedding-001 supports flexible dimensions; pin to 768 to match Elasticsearch index
        requestBody.put("output_dimensionality", 768);

        Map<String, Object> part = Map.of("text", text);
        Map<String, Object> content = Map.of("parts", List.of(part));
        requestBody.put("content", content);

        try {
            String responseStr = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseStr);
            JsonNode valuesNode = root.path("embedding").path("values");

            List<Float> vector = new ArrayList<>();
            if (valuesNode.isArray()) {
                for (JsonNode val : valuesNode) {
                    vector.add((float) val.asDouble());
                }
            }
            log.debug("Generated Gemini embedding vector of size {} for input text.", vector.size());
            return vector;
        } catch (Exception e) {
            log.error("Failed to generate embedding with Gemini API model {}: {}", embeddingModel, e.getMessage(), e);
            throw new RuntimeException("Error generating Gemini text embedding: " + e.getMessage(), e);
        }
    }

    @Override
    public String getProviderName() {
        return "gemini";
    }

    private List<Float> createFallbackVector(int size) {
        List<Float> vector = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            vector.add(0.01f);
        }
        return vector;
    }
}
