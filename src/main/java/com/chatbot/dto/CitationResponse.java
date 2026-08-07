package com.chatbot.dto;

public class CitationResponse {

    private String sourceName;
    private Integer pageNumber;
    private String contentType;
    private String snippet;
    private Double score;

    public CitationResponse() {}

    public CitationResponse(String sourceName, Integer pageNumber, String contentType, String snippet, Double score) {
        this.sourceName = sourceName;
        this.pageNumber = pageNumber;
        this.contentType = contentType;
        this.snippet = snippet;
        this.score = score;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String sourceName;
        private Integer pageNumber;
        private String contentType;
        private String snippet;
        private Double score;

        public Builder sourceName(String sourceName) { this.sourceName = sourceName; return this; }
        public Builder pageNumber(Integer pageNumber) { this.pageNumber = pageNumber; return this; }
        public Builder contentType(String contentType) { this.contentType = contentType; return this; }
        public Builder snippet(String snippet) { this.snippet = snippet; return this; }
        public Builder score(Double score) { this.score = score; return this; }

        public CitationResponse build() {
            return new CitationResponse(sourceName, pageNumber, contentType, snippet, score);
        }
    }

    public String getSourceName() { return sourceName; }
    public void setSourceName(String sourceName) { this.sourceName = sourceName; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public String getSnippet() { return snippet; }
    public void setSnippet(String snippet) { this.snippet = snippet; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
}
