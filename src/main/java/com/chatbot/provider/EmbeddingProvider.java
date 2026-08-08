package com.chatbot.provider;

import org.springframework.ai.embedding.EmbeddingModel;

/**
 * Abstraction for embedding-generation strategies.
 * <p>
 * Each implementation is scoped to a Spring profile (ollama, gemini, openai) so that
 * the correct provider is selected at runtime without conditional logic in consumers.
 * Extends Spring AI's {@link EmbeddingModel} so any provider can be injected directly
 * into Spring AI components such as {@code PgVectorStore}.
 */
public interface EmbeddingProvider extends EmbeddingModel {

    /**
     * @return the provider name (e.g. "ollama", "gemini", "openai") for logging and diagnostics
     */
    String getProviderName();
}
