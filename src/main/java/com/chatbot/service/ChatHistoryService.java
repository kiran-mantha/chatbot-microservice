package com.chatbot.service;

import com.chatbot.entity.ChatMessageEntity;
import com.chatbot.entity.ChatSessionEntity;
import com.chatbot.repository.ChatMessageRepository;
import com.chatbot.repository.ChatSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ChatHistoryService {

    private static final Logger log = LoggerFactory.getLogger(ChatHistoryService.class);

    private final ChatMessageRepository chatMessageRepository;
    private final ChatSessionRepository chatSessionRepository;

    public ChatHistoryService(ChatMessageRepository chatMessageRepository,
                              ChatSessionRepository chatSessionRepository) {
        this.chatMessageRepository = chatMessageRepository;
        this.chatSessionRepository = chatSessionRepository;
    }

    @Transactional
    public void saveUserMessage(String sessionId, String content) {
        ensureSessionExists(sessionId);
        ChatMessageEntity msg = ChatMessageEntity.builder()
                .sessionId(sessionId)
                .role("user")
                .content(content)
                .build();
        chatMessageRepository.save(msg);
        log.debug("Saved user message for session: {}", sessionId);
    }

    @Transactional
    public void saveAssistantMessage(String sessionId, String content) {
        ensureSessionExists(sessionId);
        ChatMessageEntity msg = ChatMessageEntity.builder()
                .sessionId(sessionId)
                .role("assistant")
                .content(content)
                .build();
        chatMessageRepository.save(msg);
        log.debug("Saved assistant message for session: {}", sessionId);
    }

    public List<ChatMessageEntity> loadHistory(String sessionId) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            return List.of();
        }
        return chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
    }

    public List<String> loadFormattedHistory(String sessionId) {
        List<ChatMessageEntity> messages = loadHistory(sessionId);
        return messages.stream()
                .map(m -> m.getRole().toUpperCase() + ": " + m.getContent())
                .toList();
    }

    public List<ChatSessionEntity> listSessionsForUser(String userId) {
        return chatSessionRepository.findByUserIdOrderByUpdatedAtDesc(userId);
    }

    @Transactional
    public void deleteSession(String sessionId) {
        chatMessageRepository.deleteBySessionId(sessionId);
        chatSessionRepository.deleteById(sessionId);
        log.info("Deleted session and messages for sessionId: {}", sessionId);
    }

    public String ensureSessionExists(String sessionId) {
        String effectiveSessionId = (sessionId != null && !sessionId.trim().isEmpty()) ? sessionId : UUID.randomUUID().toString();
        if (!chatSessionRepository.existsById(effectiveSessionId)) {
            ChatSessionEntity session = ChatSessionEntity.builder()
                    .id(effectiveSessionId)
                    .userId("default_user")
                    .sessionTitle("New Conversation")
                    .summary("")
                    .build();
            chatSessionRepository.save(session);
        }
        return effectiveSessionId;
    }
}
