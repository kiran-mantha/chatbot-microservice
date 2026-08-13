package com.chatbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
public class PromptConfig {

    private static final Logger log = LoggerFactory.getLogger(PromptConfig.class);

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

    @Value("classpath:prompts/image-description-prompt.md")
    private Resource imagePromptResource;

    @Bean(name = "imageDescriptionPrompt")
    public String imageDescriptionPrompt() {
        try {
            String promptContent = new String(imagePromptResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            log.info("Successfully loaded image description prompt from {} (Length: {} characters)",
                     imagePromptResource.getFilename(), promptContent.length());
            return promptContent;
        } catch (IOException e) {
            log.error("Failed to load image description prompt. Falling back to default.", e);
            return "Describe this image in detail for retrieval and search purposes.";
        }
    }
}
