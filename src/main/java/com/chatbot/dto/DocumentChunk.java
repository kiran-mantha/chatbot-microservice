package com.chatbot.dto;

import java.util.List;

public class DocumentChunk {

    private String id;
    private String fileName;
    private String fileType;
    private int chunkIndex;
    private String content;
    private List<Float> vector;

    public DocumentChunk() {}

    public DocumentChunk(String id, String fileName, String fileType, int chunkIndex, String content, List<Float> vector) {
        this.id = id;
        this.fileName = fileName;
        this.fileType = fileType;
        this.chunkIndex = chunkIndex;
        this.content = content;
        this.vector = vector;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String id;
        private String fileName;
        private String fileType;
        private int chunkIndex;
        private String content;
        private List<Float> vector;

        public Builder id(String id) { this.id = id; return this; }
        public Builder fileName(String fileName) { this.fileName = fileName; return this; }
        public Builder fileType(String fileType) { this.fileType = fileType; return this; }
        public Builder chunkIndex(int chunkIndex) { this.chunkIndex = chunkIndex; return this; }
        public Builder content(String content) { this.content = content; return this; }
        public Builder vector(List<Float> vector) { this.vector = vector; return this; }

        public DocumentChunk build() {
            return new DocumentChunk(id, fileName, fileType, chunkIndex, content, vector);
        }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFileType() { return fileType; }
    public void setFileType(String fileType) { this.fileType = fileType; }
    public int getChunkIndex() { return chunkIndex; }
    public void setChunkIndex(int chunkIndex) { this.chunkIndex = chunkIndex; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public List<Float> getVector() { return vector; }
    public void setVector(List<Float> vector) { this.vector = vector; }
}
