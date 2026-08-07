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

    @Value("${chatbot.memory.history-window:10}")
    private int historyWindow;

    @Value("${chatbot.memory.summarize-after:4}")
    private int summarizeAfterTurns;

    @Value("${chatbot.memory.summarize-interval:10}")
    private int summarizeInterval;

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

        // Apply sliding window: keep only the most recent N turns to limit context size
        int totalHistoryTurns = history.size();
        if (totalHistoryTurns > historyWindow) {
            history = history.subList(totalHistoryTurns - historyWindow, totalHistoryTurns);
        }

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

        // 6. Build citations from retrieved chunks
        List<CitationResponse> citations = citationService.buildCitations(chunks);

        // 7. Update memory summary (condense conversation into running summary every N turns)
        int conversationTurns = chatHistoryService.loadHistory(effectiveSessionId).size() / 2;
        if (conversationTurns >= summarizeAfterTurns && conversationTurns % summarizeInterval == 0) {
            updateMemorySummary(effectiveSessionId, memorySummary, question, answer);
        }

        List<ChatResponse.SourceDocument> sourceDocuments = chunks.stream()
                .map(chunk -> ChatResponse.SourceDocument.builder()
                        .fileName((String) chunk.getMetadata().getOrDefault("source", "Document"))
                        .content(chunk.getContent())
                        .build())
                .toList();

        return ChatResponse.builder()
                .sessionId(effectiveSessionId)
                .answer(answer)
                .sourceDocuments(sourceDocuments)
                .citations(citations)
                .aiProvider(aiProvider.getProviderName())
                .build();
    }

    /**
     * Condenses the existing memory summary plus the latest exchange into a new running summary
     * and persists it. This keeps long conversations within context limits while preserving key facts.
     */
    private void updateMemorySummary(String sessionId, String existingSummary, String question, String answer) {
        try {
            String summarizationSystemPrompt = "You are a conversation memory manager. Your task is to maintain a concise running summary of the conversation that captures key facts, user preferences, decisions, and important context. The summary should be dense and informative, typically 1-3 sentences. Only include information that would be useful for continuing the conversation.";

            String input = "CURRENT SUMMARY:\n" + (existingSummary.isEmpty() ? "(no prior summary)" : existingSummary)
                    + "\n\nLATEST EXCHANGE:\nUser: " + question + "\nAssistant: " + answer
                    + "\n\nProvide the updated summary:";

            String newSummary = aiProvider.generateAnswer(summarizationSystemPrompt, "", input);
            memoryService.updateSummary(sessionId, newSummary);
            log.debug("Updated memory summary for session {}", sessionId);
        } catch (Exception e) {
            log.warn("Failed to update memory summary for session {}: {}", sessionId, e.getMessage());
        }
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
