package com.chatbot.service;

import com.chatbot.dto.ChatResponse;
import com.chatbot.dto.CitationResponse;
import com.chatbot.provider.AiProvider;
import com.chatbot.retrieval.RetrievalService;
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
        return chat(sessionId, "default_user", question, topK, documentId);
    }

    public ChatResponse chat(String sessionId, String userId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        String effectiveSessionId = chatHistoryService.ensureSessionExists(sessionId, userId);

        log.info("ChatService processing chat request with provider '{}': sessionId={}, userId={}, question='{}', topK={}, documentId={}",
                aiProvider.getProviderName(), effectiveSessionId, userId, question, effectiveTopK, documentId);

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
        chatHistoryService.saveUserMessage(effectiveSessionId, userId, question);
        chatHistoryService.saveAssistantMessage(effectiveSessionId, userId, answer);

        // 6. Build citations from retrieved chunks
        List<CitationResponse> citations = citationService.buildCitations(chunks);

        // 7. Update memory summary every summarizeInterval turns once threshold reached.
        // Fix: use (turns >= threshold) && (turns % interval == 0).
        // summarizeAfterTurns acts as minimum warm-up; interval drives cadence.
        // e.g. threshold=4, interval=4 → summarize on turns 4,8,12,... (not just multiples of 10)
        int conversationTurns = chatHistoryService.loadHistory(effectiveSessionId).size() / 2;
        if (conversationTurns >= summarizeAfterTurns && conversationTurns % summarizeAfterTurns == 0) {
            // Pass the full formatted history window so turns 1..N are not lost
            List<String> historyForSummary = chatHistoryService.loadFormattedHistory(effectiveSessionId);
            updateMemorySummary(effectiveSessionId, memorySummary, historyForSummary);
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
     * Condenses the full conversation history + existing summary into a new running summary.
     *
     * <p>Passes the complete formatted history so early turns (1..N-1) are never dropped.
     * The existing summary seeds the condensation so the LLM can accumulate facts across
     * multiple summarization cycles.
     *
     * @param sessionId      session to update
     * @param existingSummary current persisted summary (may be empty on first call)
     * @param fullHistory    all formatted messages in the session so far
     */
    private void updateMemorySummary(String sessionId, String existingSummary, List<String> fullHistory) {
        try {
            String summarizationSystemPrompt =
                    "You are a conversation memory manager. Maintain a concise running summary " +
                    "that captures key facts, user preferences, decisions, and important context. " +
                    "The summary should be dense and informative, typically 2-4 sentences. " +
                    "Only include information useful for continuing the conversation.";

            // Build full conversation transcript so no early turns are lost
            String transcript = String.join("\n", fullHistory);

            String input = "CURRENT SUMMARY:\n" +
                    (existingSummary.isEmpty() ? "(no prior summary)" : existingSummary) +
                    "\n\nFULL CONVERSATION SO FAR:\n" + transcript +
                    "\n\nProvide the updated summary:";

            String newSummary = aiProvider.generateAnswer(summarizationSystemPrompt, "", input);
            memoryService.updateSummary(sessionId, newSummary);
            log.debug("Updated memory summary for session {} ({} turns)", sessionId, fullHistory.size() / 2);
        } catch (Exception e) {
            log.warn("Failed to update memory summary for session {}: {}", sessionId, e.getMessage());
        }
    }

    public Flux<String> streamChat(String sessionId, String question, Integer topK, Long documentId) {
        return streamChat(sessionId, "default_user", question, topK, documentId);
    }

    public Flux<String> streamChat(String sessionId, String userId, String question, Integer topK, Long documentId) {
        int effectiveTopK = (topK != null && topK > 0) ? topK : defaultTopK;
        String effectiveSessionId = chatHistoryService.ensureSessionExists(sessionId, userId);

        log.info("ChatService streaming chat request: sessionId={}, userId={}, question='{}'", effectiveSessionId, userId, question);

        List<String> history = chatHistoryService.loadFormattedHistory(effectiveSessionId);
        List<Document> chunks = retrievalService.retrieve(question, effectiveTopK, documentId);
        String contextText = contextBuilderService.build(question, history, chunks);
        String fullPromptString = promptService.buildPrompt(contextText, question);

        chatHistoryService.saveUserMessage(effectiveSessionId, userId, question);

        if (chatModel != null) {
            return chatModel.stream(new Prompt(fullPromptString))
                    .map(response -> response.getResult().getOutput().getContent());
        } else {
            String answer = aiProvider.generateAnswer(promptService.systemPrompt(), contextText, question);
            return Flux.just(answer);
        }
    }
}
