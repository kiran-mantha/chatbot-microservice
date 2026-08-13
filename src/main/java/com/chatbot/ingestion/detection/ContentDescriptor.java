package com.chatbot.ingestion.detection;

/**
 * Normalized description of content type, used by extractors to decide whether they
 * can handle a given {@link com.chatbot.ingestion.source.IngestionSource}.
 */
public class ContentDescriptor {

    public enum Category {
        PDF,
        CSV,
        TEXT,           // txt, md, json, xml, log
        HTML,           // html files or web pages
        IMAGE,
        GITHUB_WIKI,    // GitHub wiki URL
        UNKNOWN
    }

    private final Category category;
    private final String mimeType;
    private final String extension;

    public ContentDescriptor(Category category, String mimeType, String extension) {
        this.category = category;
        this.mimeType = mimeType != null ? mimeType : "";
        this.extension = extension != null ? extension.toLowerCase() : "";
    }

    public Category getCategory() {
        return category;
    }

    public String getMimeType() {
        return mimeType;
    }

    public String getExtension() {
        return extension;
    }
}
