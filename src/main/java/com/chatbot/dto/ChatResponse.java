package com.chatbot.dto;

import java.util.List;

public class ChatResponse {

    private String sessionId;
    private String answer;
    private List<SourceDocument> sourceDocuments;
    private List<CitationResponse> citations;
    private String aiProvider;

    public ChatResponse() {}

    public ChatResponse(String sessionId, String answer, List<SourceDocument> sourceDocuments, List<CitationResponse> citations, String aiProvider) {
        this.sessionId = sessionId;
        this.answer = answer;
        this.sourceDocuments = sourceDocuments;
        this.citations = citations;
        this.aiProvider = aiProvider;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String sessionId;
        private String answer;
        private List<SourceDocument> sourceDocuments;
        private List<CitationResponse> citations;
        private String aiProvider;

        public Builder sessionId(String sessionId) { this.sessionId = sessionId; return this; }
        public Builder answer(String answer) { this.answer = answer; return this; }
        public Builder sourceDocuments(List<SourceDocument> sourceDocuments) { this.sourceDocuments = sourceDocuments; return this; }
        public Builder citations(List<CitationResponse> citations) { this.citations = citations; return this; }
        public Builder aiProvider(String aiProvider) { this.aiProvider = aiProvider; return this; }

        public ChatResponse build() {
            return new ChatResponse(sessionId, answer, sourceDocuments, citations, aiProvider);
        }
    }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public List<SourceDocument> getSourceDocuments() { return sourceDocuments; }
    public void setSourceDocuments(List<SourceDocument> sourceDocuments) { this.sourceDocuments = sourceDocuments; }
    public List<CitationResponse> getCitations() { return citations; }
    public void setCitations(List<CitationResponse> citations) { this.citations = citations; }
    public String getAiProvider() { return aiProvider; }
    public void setAiProvider(String aiProvider) { this.aiProvider = aiProvider; }

    public static class SourceDocument {
        private String fileName;
        private String content;
        private Double score;

        public SourceDocument() {}

        public SourceDocument(String fileName, String content, Double score) {
            this.fileName = fileName;
            this.content = content;
            this.score = score;
        }

        public static SourceDocumentBuilder builder() {
            return new SourceDocumentBuilder();
        }

        public static class SourceDocumentBuilder {
            private String fileName;
            private String content;
            private Double score;

            public SourceDocumentBuilder fileName(String fileName) { this.fileName = fileName; return this; }
            public SourceDocumentBuilder content(String content) { this.content = content; return this; }
            public SourceDocumentBuilder score(Double score) { this.score = score; return this; }

            public SourceDocument build() {
                return new SourceDocument(fileName, content, score);
            }
        }

        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public Double getScore() { return score; }
        public void setScore(Double score) { this.score = score; }
    }
}
