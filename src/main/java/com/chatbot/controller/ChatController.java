package com.chatbot.controller;

import com.chatbot.dto.ChatRequest;
import com.chatbot.dto.ChatResponse;
import com.chatbot.service.RagChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ChatController {

    private final RagChatService ragChatService;

    @PostMapping("/chat/query")
    public ResponseEntity<ChatResponse> queryChatbot(@Valid @RequestBody ChatRequest chatRequest) {
        log.info("Received chat query request: {}", chatRequest.getQuery());
        ChatResponse response = ragChatService.processUserQuery(chatRequest);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> healthCheck() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "chatbot-microservice",
                "authDecoupled", "true"
        ));
    }
}
