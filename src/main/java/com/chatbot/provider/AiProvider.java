package com.chatbot.provider;

public interface AiProvider {

    String generateAnswer(String systemPrompt, String contextDocs, String userQuery);

    String getProviderName();
}
