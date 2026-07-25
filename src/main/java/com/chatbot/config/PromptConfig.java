package com.chatbot.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
@Configuration
public class PromptConfig {

    @Value("${chatbot.prompt.path:classpath:prompts/system-guardrail.md}")
    private Resource promptResource;

    @Bean(name = "systemGuardrailPrompt")
    public String systemGuardrailPrompt() {
        try {
            String promptContent = new String(promptResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            log.info("Successfully loaded system guardrail prompt from {} (Length: {} characters)", 
                     promptResource.getFilename(), promptContent.length());
            return promptContent;
        } catch (IOException e) {
            log.error("Failed to load system guardrail prompt from {}. Falling back to default guardrails.", promptResource, e);
            return "You are an AI application assistant. Answer user queries strictly using the provided reference context documents. If the context does not contain the answer, politely refuse.";
        }
    }
}
