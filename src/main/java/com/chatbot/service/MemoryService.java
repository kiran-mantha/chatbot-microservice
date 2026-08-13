package com.chatbot.service;

import com.chatbot.entity.ChatSessionEntity;
import com.chatbot.repository.ChatSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class MemoryService {

    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);

    private final ChatSessionRepository chatSessionRepository;

    public MemoryService(ChatSessionRepository chatSessionRepository) {
        this.chatSessionRepository = chatSessionRepository;
    }

    public String getSummary(String sessionId) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            return "";
        }
        Optional<ChatSessionEntity> sessionOpt = chatSessionRepository.findById(sessionId);
        // Null-safe: DB column may be NULL for newly created sessions
        return sessionOpt.map(s -> s.getSummary() != null ? s.getSummary() : "").orElse("");
    }

    @Transactional
    public void updateSummary(String sessionId, String newSummaryText) {
        if (sessionId == null || sessionId.trim().isEmpty()) return;
        if (newSummaryText == null || newSummaryText.isBlank()) {
            log.warn("updateSummary called with blank summary for session: {} — skipping", sessionId);
            return;
        }

        Optional<ChatSessionEntity> sessionOpt = chatSessionRepository.findById(sessionId);
        if (sessionOpt.isPresent()) {
            ChatSessionEntity session = sessionOpt.get();
            session.setSummary(newSummaryText);
            chatSessionRepository.save(session);
            log.info("Updated memory summary for session: {}", sessionId);
        } else {
            // Session may have been deleted between reads — log prominently rather than silently drop
            log.warn("updateSummary: session '{}' not found in DB — summary update skipped. " +
                     "This may indicate a race condition or premature session deletion.", sessionId);
        }
    }
}
