package com.chatbot.extraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.extraction.image.ImageExtractor;
import com.chatbot.extraction.image.OllamaImageExtractor;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.FileUploadSource;
import com.chatbot.provider.ImageVisionProvider;

public class ImageExtractorPromptTest {

    private static final String DEFAULT_PROMPT = "Describe the image in detail.";
    private static final String CUSTOM_PROMPT = "List every component visible in this diagram.";

    private static final byte[] MINIMAL_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x02, 0x00, 0x00, 0x00, (byte) 0x90, 0x77, 0x53, (byte) 0xDE,
            0x00, 0x00, 0x00, 0x0C, 0x49, 0x44, 0x41, 0x54, 0x08, (byte) 0xD7,
            0x63, (byte) 0xF8, (byte) 0xCF, (byte) 0xC0, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01,
            (byte) 0xE2, 0x21, (byte) 0xBC, 0x33, 0x00, 0x00, 0x00, 0x00,
            0x49, 0x45, 0x4E, 0x44, (byte) 0xAE, 0x42, 0x60, (byte) 0x82
    };

    private static class CapturingVisionProvider implements ImageVisionProvider {
        String capturedPrompt;

        @Override
        public String describeImage(byte[] imageBytes, String filename) throws DocumentExtractionException {
            return describeImage(imageBytes, filename, null);
        }

        @Override
        public String describeImage(byte[] imageBytes, String filename, String customPrompt)
                throws DocumentExtractionException {
            capturedPrompt = (customPrompt != null && !customPrompt.isBlank()) ? customPrompt : DEFAULT_PROMPT;
            return "description via " + capturedPrompt;
        }
    }

    private FileUploadSource pngSource() {
        MockMultipartFile mock = new MockMultipartFile("img", "test.png", "image/png", MINIMAL_PNG);
        return new FileUploadSource(mock);
    }

    @Test
    void imageExtractor_usesCustomPromptWhenProvided() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        ImageExtractor extractor = new ImageExtractor(provider);
        extractor.extract(pngSource(), CUSTOM_PROMPT);
        assertEquals(CUSTOM_PROMPT, provider.capturedPrompt);
    }

    @Test
    void imageExtractor_usesDefaultPromptWhenNullProvided() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        ImageExtractor extractor = new ImageExtractor(provider);
        extractor.extract(pngSource(), null);
        assertEquals(DEFAULT_PROMPT, provider.capturedPrompt);
    }

    @Test
    void imageExtractor_usesDefaultPromptWhenBlankProvided() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        ImageExtractor extractor = new ImageExtractor(provider);
        extractor.extract(pngSource(), "   ");
        assertEquals(DEFAULT_PROMPT, provider.capturedPrompt);
    }

    @Test
    void imageExtractor_noArgExtractUsesDefaultPrompt() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        ImageExtractor extractor = new ImageExtractor(provider);
        extractor.extract(pngSource());
        assertEquals(DEFAULT_PROMPT, provider.capturedPrompt);
    }

    @Test
    void ollamaImageExtractor_usesCustomPromptWhenProvided() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        OllamaImageExtractor extractor = new OllamaImageExtractor(provider);
        extractor.extract(pngSource(), CUSTOM_PROMPT);
        assertEquals(CUSTOM_PROMPT, provider.capturedPrompt);
    }

    @Test
    void ollamaImageExtractor_usesDefaultPromptWhenNullProvided() throws DocumentExtractionException {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        OllamaImageExtractor extractor = new OllamaImageExtractor(provider);
        extractor.extract(pngSource(), null);
        assertEquals(DEFAULT_PROMPT, provider.capturedPrompt);
    }

    @Test
    void imageExtractor_supportsImageCategory() {
        CapturingVisionProvider provider = new CapturingVisionProvider();
        ImageExtractor extractor = new ImageExtractor(provider);
        ContentDescriptor desc = new ContentDescriptor(ContentDescriptor.Category.IMAGE, "image/png", "png");
        assertTrue(extractor.supports(desc));
    }
}