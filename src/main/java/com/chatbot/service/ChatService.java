package com.chatbot.service;

import com.chatbot.dto.ChatResponse;
import com.chatbot.dto.CitationResponse;
import com.chatbot.provider.AiProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final RetrievalService retrievalService;
    private final ContextBuilderService contextBuilderService;
    private final PromptService promptService;
    private final CitationService citationService;
    private final ChatHistoryService chatHistoryService;
    private final MemoryService memoryService;
    private final AiProvider aiProvider;
    private final ChatModel chatModel;

    @Value("${chatbot.rag.top-k:4}")
    private int defaultTopK;

    public ChatService(RetrievalService retrievalService,
                       ContextBuilderService contextBuilderService,
                       PromptService promptService,
                       CitationService citationService,
                       ChatHistoryService chatHistoryService,
                       MemoryService memoryService,
                       AiProvider aiProvider,
                       @Autowired(required = false) ChatModel chatModel) {
        this.retrievalService = retrievalService;
        this.contextBuilderService = contextBuilderService;
        this.promptService = promptService;
        this.citationService = citationService;
        this.chatHistoryService = chatHistoryService;
        this.memoryService = memoryService;
        this.aiProvider = aiProvider;
        this.chatModel = chatModel;
    }

    public ChatResponse chat(String sessionId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        String effectiveSessionId = chatHistoryService.ensureSessionExists(sessionId);

        log.info("ChatService processing chat request with provider '{}': sessionId={}, question='{}', topK={}, documentId={}",
                aiProvider.getProviderName(), effectiveSessionId, question, effectiveTopK, documentId);

        // 1. Retrieve history and memory summary
        List<String> history = chatHistoryService.loadFormattedHistory(effectiveSessionId);
        String memorySummary = memoryService.getSummary(effectiveSessionId);

        // 2. Retrieve Knowledge Chunks
        List<Document> chunks = retrievalService.retrieve(question, effectiveTopK, documentId);

        // 3. Build Context
        String contextText = contextBuilderService.build(question, history, chunks);
        if (!memorySummary.isEmpty()) {
            contextText = "CONVERSATION MEMORY SUMMARY:\n" + memorySummary + "\n\n" + contextText;
        }

        // 4. Generate Answer via active AiProvider profile
        String answer = aiProvider.generateAnswer(promptService.systemPrompt(), contextText, question);

        // 5. Persist turn into Chat History
        chatHistoryService.saveUserMessage(effectiveSessionId, question);
        chatHistoryService.saveAssistantMessage(effectiveSessionId, answer);

        List<ChatResponse.SourceDocument> sourceDocuments = chunks.stream()
                .map(chunk -> ChatResponse.SourceDocument.builder()
                        .fileName((String) chunk.getMetadata().getOrDefault("source", "Document"))
                        .content(chunk.getContent())
                        .build())
                .toList();

        return ChatResponse.builder()
                .answer(answer)
                .sourceDocuments(sourceDocuments)
                .aiProvider(aiProvider.getProviderName())
                .build();
    }

    public Flux<String> streamChat(String sessionId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        String effectiveSessionId = chatHistoryService.ensureSessionExists(sessionId);

        log.info("ChatService streaming chat request: sessionId={}, question='{}'", effectiveSessionId, question);

        List<String> history = chatHistoryService.loadFormattedHistory(effectiveSessionId);
        List<Document> chunks = retrievalService.retrieve(question, effectiveTopK, documentId);
        String contextText = contextBuilderService.build(question, history, chunks);
        String fullPromptString = promptService.buildPrompt(contextText, question);

        chatHistoryService.saveUserMessage(effectiveSessionId, question);

        if (chatModel != null) {
            return chatModel.stream(new Prompt(fullPromptString))
                    .map(response -> response.getResult().getOutput().getContent());
        } else {
            String answer = aiProvider.generateAnswer(promptService.systemPrompt(), contextText, question);
            return Flux.just(answer);
        }
    }
}
