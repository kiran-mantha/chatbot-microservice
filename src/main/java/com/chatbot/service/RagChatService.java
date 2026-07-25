package com.chatbot.service;

import com.chatbot.dto.ChatRequest;
import com.chatbot.dto.ChatResponse;
import com.chatbot.provider.AiProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class RagChatService {

    private final Map<String, AiProvider> aiProviders;
    private final EmbeddingService embeddingService;
    private final VectorSearchService vectorSearchService;
    private final String systemGuardrailPrompt;

    @Value("${chatbot.ai.provider:gemini}")
    private String activeProviderName;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public RagChatService(Map<String, AiProvider> aiProviders,
                          EmbeddingService embeddingService,
                          VectorSearchService vectorSearchService,
                          @Qualifier("systemGuardrailPrompt") String systemGuardrailPrompt) {
        this.aiProviders = aiProviders;
        this.embeddingService = embeddingService;
        this.vectorSearchService = vectorSearchService;
        this.systemGuardrailPrompt = systemGuardrailPrompt;
    }

    public ChatResponse processUserQuery(ChatRequest chatRequest) {
        String userQuery = chatRequest.getQuery();
        int topK = (chatRequest.getTopK() != null && chatRequest.getTopK() > 0) ? chatRequest.getTopK() : defaultTopK;

        log.info("Processing RAG chat query: '{}' (topK={})", userQuery, topK);

        // 1. Generate Query Vector Embedding
        List<Float> queryEmbedding = embeddingService.generateEmbedding(userQuery);

        // 2. Perform Similarity Vector Search in Elasticsearch
        List<ChatResponse.SourceDocument> sourceDocuments = vectorSearchService.searchSimilarChunks(queryEmbedding, topK);

        // 3. Assemble Context Section
        String contextText;
        if (sourceDocuments.isEmpty()) {
            contextText = "No relevant context documents were found in the knowledge base.";
        } else {
            contextText = sourceDocuments.stream()
                    .map(doc -> String.format("[Document: %s]\n%s", doc.getFileName(), doc.getContent()))
                    .collect(Collectors.joining("\n\n---\n\n"));
        }

        // 4. Resolve Active AI Provider
        AiProvider selectedProvider = resolveAiProvider(activeProviderName);
        log.info("Using AI Provider: {}", selectedProvider.getProviderName());

        // 5. Generate AI Answer with System Prompt + Context + Query
        String aiAnswer = selectedProvider.generateAnswer(systemGuardrailPrompt, contextText, userQuery);

        return ChatResponse.builder()
                .answer(aiAnswer)
                .sourceDocuments(sourceDocuments)
                .aiProvider(selectedProvider.getProviderName())
                .build();
    }

    private AiProvider resolveAiProvider(String providerName) {
        String beanName = providerName.toLowerCase() + "AiProvider";
        AiProvider provider = aiProviders.get(beanName);
        if (provider != null) {
            return provider;
        }
        // Fallback to geminiAiProvider
        log.warn("Configured AI Provider '{}' not found. Defaulting to geminiAiProvider.", providerName);
        return aiProviders.getOrDefault("geminiAiProvider", aiProviders.values().iterator().next());
    }
}
