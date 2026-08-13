package com.chatbot.dto;

import jakarta.validation.constraints.NotBlank;

public class ChatRequest {

    private String sessionId;

    private String userId;

    @NotBlank(message = "Query cannot be blank")
    private String query;

    private Long documentId;

    private Integer topK = 4;

    public ChatRequest() {}

    public ChatRequest(String sessionId, String userId, String query, Long documentId, Integer topK) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.query = query;
        this.documentId = documentId;
        this.topK = topK != null ? topK : 4;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String sessionId;
        private String userId;
        private String query;
        private Long documentId;
        private Integer topK = 4;

        public Builder sessionId(String sessionId) { this.sessionId = sessionId; return this; }
        public Builder userId(String userId) { this.userId = userId; return this; }
        public Builder query(String query) { this.query = query; return this; }
        public Builder documentId(Long documentId) { this.documentId = documentId; return this; }
        public Builder topK(Integer topK) { this.topK = topK; return this; }

        public ChatRequest build() {
            return new ChatRequest(sessionId, userId, query, documentId, topK);
        }
    }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public Long getDocumentId() { return documentId; }
    public void setDocumentId(Long documentId) { this.documentId = documentId; }
    public Integer getTopK() { return topK; }
    public void setTopK(Integer topK) { this.topK = topK; }
}
