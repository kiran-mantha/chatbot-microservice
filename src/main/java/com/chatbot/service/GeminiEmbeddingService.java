package com.chatbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Profile("gemini")
@Primary
@Component("geminiEmbeddingClient")
public class GeminiEmbeddingService implements EmbeddingModel {

    private static final Logger log = LoggerFactory.getLogger(GeminiEmbeddingService.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${chatbot.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${chatbot.ai.gemini.embedding-model:gemini-embedding-001}")
    private String embeddingModel;

    public GeminiEmbeddingService(ObjectMapper objectMapper) {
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
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> instructions = request.getInstructions();
        List<Embedding> embeddings = new ArrayList<>();
        for (int i = 0; i < instructions.size(); i++) {
            List<Double> vector = generateEmbedding(instructions.get(i));
            embeddings.add(new Embedding(vector, i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public List<Double> embed(String text) {
        return generateEmbedding(text);
    }

    @Override
    public List<Double> embed(Document document) {
        return generateEmbedding(document.getContent());
    }

    @Override
    public int dimensions() {
        return 768;
    }

    public List<Double> generateEmbedding(String text) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured. Please set the GEMINI_API_KEY environment variable.");
        }

        String cleanApiKey = apiKey.trim().replaceAll("^\"|\"$", "");

        // Log a masked version of the key so we can confirm which key is being used
        String maskedKey = cleanApiKey.length() > 8
                ? cleanApiKey.substring(0, 4) + "..." + cleanApiKey.substring(cleanApiKey.length() - 4)
                : "(too short)";
        log.info("Generating Gemini embedding with model '{}' (key: {})", embeddingModel, maskedKey);

        String url = String.format("https://generativelanguage.googleapis.com/v1beta/models/%s:embedContent?key=%s",
                embeddingModel, cleanApiKey);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("outputDimensionality", 768);
        Map<String, Object> part = Map.of("text", text);
        Map<String, Object> content = Map.of("parts", List.of(part));
        requestBody.put("content", content);

        String responseStr = restClient.post()
                .uri(url)
                .header("x-goog-api-key", cleanApiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(String.class);

        try {
            JsonNode root = objectMapper.readTree(responseStr);
            JsonNode valuesNode = root.path("embedding").path("values");

            List<Double> vector = new ArrayList<>();
            if (valuesNode.isArray()) {
                for (JsonNode val : valuesNode) {
                    vector.add(val.asDouble());
                }
            }
            return vector;
        } catch (Exception e) {
            log.error("Failed to parse Gemini embedding response: {}", e.getMessage());
            throw new RuntimeException("Failed to parse Gemini embedding response: " + e.getMessage(), e);
        }
    }
}
