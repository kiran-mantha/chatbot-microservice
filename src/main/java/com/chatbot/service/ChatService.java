package com.chatbot.service;

import com.chatbot.dto.ChatResponse;
import com.chatbot.dto.CitationResponse;
import com.chatbot.provider.AiProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final RetrievalService retrievalService;
    private final ContextBuilderService contextBuilderService;
    private final PromptService promptService;
    private final CitationService citationService;
    private final ChatModel chatModel;
    private final Map<String, AiProvider> customAiProviders;

    @Value("${chatbot.ai.provider:ollama}")
    private String activeProviderName;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public ChatService(RetrievalService retrievalService,
                       ContextBuilderService contextBuilderService,
                       PromptService promptService,
                       CitationService citationService,
                       ChatModel chatModel,
                       Map<String, AiProvider> customAiProviders) {
        this.retrievalService = retrievalService;
        this.contextBuilderService = contextBuilderService;
        this.promptService = promptService;
        this.citationService = citationService;
        this.chatModel = chatModel;
        this.customAiProviders = customAiProviders;
    }

    public ChatResponse chat(String sessionId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        log.info("ChatService processing chat request: sessionId={}, question='{}', topK={}, documentId={}",
                sessionId, question, effectiveTopK, documentId);

        List<Document> chunks = retrievalService.retrieve(question, effectiveTopK, documentId);
        String contextText = contextBuilderService.build(question, List.of(), chunks);
        List<CitationResponse> citations = citationService.buildCitations(chunks);

        String answer;
        String providerNameUsed = activeProviderName;

        if ("gemini".equalsIgnoreCase(activeProviderName) && customAiProviders.containsKey("geminiAiProvider")) {
            AiProvider geminiProvider = customAiProviders.get("geminiAiProvider");
            answer = geminiProvider.generateAnswer(promptService.systemPrompt(), contextText, question);
            providerNameUsed = "gemini";
        } else {
            String fullPromptString = promptService.buildPrompt(contextText, question);
            answer = chatModel.call(new Prompt(fullPromptString)).getResult().getOutput().getContent();
            providerNameUsed = "ollama-mistral";
        }

        List<ChatResponse.SourceDocument> sourceDocuments = chunks.stream()
                .map(chunk -> ChatResponse.SourceDocument.builder()
                        .fileName((String) chunk.getMetadata().getOrDefault("source", "Document"))
                        .content(chunk.getContent())
                        .build())
                .toList();

        return ChatResponse.builder()
                .answer(answer)
                .sourceDocuments(sourceDocuments)
                .aiProvider(providerNameUsed)
                .build();
    }

    public Flux<String> streamChat(String sessionId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        log.info("ChatService streaming chat request: sessionId={}, question='{}'", sessionId, question);

        List<Document> chunks = retrievalService.retrieve(question, effectiveTopK, documentId);
        String contextText = contextBuilderService.build(question, List.of(), chunks);
        String fullPromptString = promptService.buildPrompt(contextText, question);

        return chatModel.stream(new Prompt(fullPromptString))
                .map(response -> response.getResult().getOutput().getContent());
    }
}
