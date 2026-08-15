package com.chatbot.extraction.image;

import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import com.chatbot.provider.ImageVisionProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@Profile("ollama")
public class OllamaImageExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(OllamaImageExtractor.class);

    private final ImageVisionProvider visionProvider;

    public OllamaImageExtractor(ImageVisionProvider visionProvider) {
        this.visionProvider = visionProvider;
    }

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.IMAGE;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        return extract(source, null);
    }

    @Override
    public List<Document> extract(IngestionSource source, String imagePrompt) throws DocumentExtractionException {
        String filename = source.getFileName();

        byte[] imageBytes;
        try (InputStream is = source.openStream()) {
            imageBytes = is.readAllBytes();
        } catch (Exception e) {
            throw new DocumentExtractionException("Failed to read image file: " + filename, e);
        }

        if (imageBytes.length == 0) {
            throw new DocumentExtractionException("Image file is empty: " + filename);
        }

        log.info("Extracting image description for '{}' ({} bytes)", filename, imageBytes.length);

        String description = visionProvider.describeImage(imageBytes, filename, imagePrompt);

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("source", filename);
        metadata.put("content_type", "image_description");
        metadata.put("original_size_bytes", imageBytes.length);

        return List.of(new Document(description, metadata));
    }
}

