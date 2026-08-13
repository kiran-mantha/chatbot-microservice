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
@RequestMapping("/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;
    private final ChatHistoryService chatHistoryService;

    public ChatController(ChatService chatService, ChatHistoryService chatHistoryService) {
        this.chatService = chatService;
        this.chatHistoryService = chatHistoryService;
    }

    @PostMapping("")
    public ResponseEntity<ChatResponse> chat(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ChatRequest chatRequest) {
        String userId = resolveUserId(authHeader, chatRequest.getUserId());
        log.info("Received chat request: sessionId={}, userId={}, query={}", chatRequest.getSessionId(), userId, chatRequest.getQuery());
        ChatResponse response = chatService.chat(
                chatRequest.getSessionId(),
                userId,
                chatRequest.getQuery(),
                chatRequest.getTopK(),
                chatRequest.getDocumentId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/query")
    public ResponseEntity<ChatResponse> chatQuery(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ChatRequest chatRequest) {
        return chat(authHeader, chatRequest);
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamChat(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ChatRequest chatRequest) {
        String userId = resolveUserId(authHeader, chatRequest.getUserId());
        log.info("Received streaming chat request for sessionId={}, userId={}", chatRequest.getSessionId(), userId);
        return chatService.streamChat(
                chatRequest.getSessionId(),
                userId,
                chatRequest.getQuery(),
                chatRequest.getTopK(),
                chatRequest.getDocumentId());
    }

    private String resolveUserId(String authHeader, String requestUserId) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                String[] parts = token.split("\\.");
                if (parts.length >= 2) {
                    byte[] decoded = java.util.Base64.getUrlDecoder().decode(parts[1]);
                    String payload = new String(decoded, java.nio.charset.StandardCharsets.UTF_8);
                    com.fasterxml.jackson.databind.JsonNode jsonNode = new com.fasterxml.jackson.databind.ObjectMapper().readTree(payload);
                    if (jsonNode.has("username")) {
                        return jsonNode.get("username").asText();
                    } else if (jsonNode.has("user_id")) {
                        return jsonNode.get("user_id").asText();
                    } else if (jsonNode.has("sub")) {
                        return jsonNode.get("sub").asText();
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to parse user from Auth token: {}", e.getMessage());
            }
        }
        if (requestUserId != null && !requestUserId.trim().isEmpty()) {
            return requestUserId.trim();
        }
        return "default_user";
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
                "chatHistoryService", "enabled"));
    }
}
