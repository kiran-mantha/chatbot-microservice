package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class PromptService {

    private static final Logger log = LoggerFactory.getLogger(PromptService.class);

    private final String systemGuardrailPrompt;

    public PromptService(@Qualifier("systemGuardrailPrompt") String systemGuardrailPrompt) {
        this.systemGuardrailPrompt = systemGuardrailPrompt;
    }

    public String systemPrompt() {
        return systemGuardrailPrompt;
    }

    public String buildPrompt(String contextText, String userQuestion) {
        return String.format(
                "SYSTEM INSTRUCTIONS:\n%s\n\nCONTEXT DOCUMENTS:\n%s\n\nUSER QUESTION:\n%s",
                systemGuardrailPrompt,
                contextText != null && !contextText.trim().isEmpty() ? contextText : "No relevant context found.",
                userQuestion
        );
    }
}
