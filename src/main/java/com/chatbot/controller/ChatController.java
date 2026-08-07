package com.chatbot.controller;

import com.chatbot.dto.ChatRequest;
import com.chatbot.dto.ChatResponse;
import com.chatbot.entity.ChatMessageEntity;
import com.chatbot.entity.ChatSessionEntity;
import com.chatbot.service.ChatHistoryService;
import com.chatbot.service.ChatService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;
    private final ChatHistoryService chatHistoryService;

    public ChatController(ChatService chatService, ChatHistoryService chatHistoryService) {
        this.chatService = chatService;
        this.chatHistoryService = chatHistoryService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest chatRequest) {
        log.info("Received chat request: sessionId={}, query={}", chatRequest.getSessionId(), chatRequest.getQuery());
        ChatResponse response = chatService.chat(
                chatRequest.getSessionId(),
                chatRequest.getQuery(),
                chatRequest.getTopK(),
                chatRequest.getDocumentId()
        );
        return ResponseEntity.ok(response);
    }

    @PostMapping("/chat/query")
    public ResponseEntity<ChatResponse> chatQuery(@Valid @RequestBody ChatRequest chatRequest) {
        return chat(chatRequest);
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamChat(@Valid @RequestBody ChatRequest chatRequest) {
        log.info("Received streaming chat request for sessionId={}", chatRequest.getSessionId());
        return chatService.streamChat(
                chatRequest.getSessionId(),
                chatRequest.getQuery(),
                chatRequest.getTopK(),
                chatRequest.getDocumentId()
        );
    }

    @GetMapping("/history/{sessionId}")
    public ResponseEntity<List<ChatMessageEntity>> history(@PathVariable("sessionId") String sessionId) {
        log.info("Fetching history for sessionId: {}", sessionId);
        return ResponseEntity.ok(chatHistoryService.loadHistory(sessionId));
    }

    @GetMapping("/sessions/{userId}")
    public ResponseEntity<List<ChatSessionEntity>> sessions(@PathVariable("userId") String userId) {
        log.info("Fetching session list for userId: {}", userId);
        return ResponseEntity.ok(chatHistoryService.listSessionsForUser(userId));
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> deleteSession(@PathVariable("id") String id) {
        log.info("Deleting session ID: {}", id);
        chatHistoryService.deleteSession(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> healthCheck() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "enterprise-rag-chatbot",
                "pgvector", "enabled",
                "memoryService", "enabled",
                "chatHistoryService", "enabled"
        ));
    }
}
