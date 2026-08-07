package com.chatbot.service;

import com.chatbot.dto.ChatRequest;
import com.chatbot.dto.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RagChatService {

    private static final Logger log = LoggerFactory.getLogger(RagChatService.class);

    private final ChatService chatService;

    public RagChatService(ChatService chatService) {
        this.chatService = chatService;
    }

    public ChatResponse processUserQuery(ChatRequest chatRequest) {
        log.info("RagChatService delegating user query to ChatService: {}", chatRequest.getQuery());
        return chatService.chat(
                chatRequest.getSessionId(),
                chatRequest.getQuery(),
                chatRequest.getTopK(),
                chatRequest.getDocumentId()
        );
    }
}
