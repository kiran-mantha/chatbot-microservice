package com.chatbot.ingestion.source;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.net.URI;
import java.util.Optional;

/**
 * {@link IngestionSource} backed by an uploaded {@link MultipartFile}.
 */
public class FileUploadSource implements IngestionSource {

    private final MultipartFile file;

    public FileUploadSource(MultipartFile file) {
        this.file = file;
    }

    @Override
    public String getContentType() {
        return file.getContentType() != null ? file.getContentType() : "";
    }

    @Override
    public String getFileName() {
        return file.getOriginalFilename() != null ? file.getOriginalFilename() : "uploaded-file";
    }

    @Override
    public InputStream openStream() throws Exception {
        return file.getInputStream();
    }

    @Override
    public Optional<URI> getSourceUri() {
        return Optional.empty();
    }

    @Override
    public long getSizeBytes() {
        return file.getSize();
    }
}
