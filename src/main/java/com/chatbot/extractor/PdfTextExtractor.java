package com.chatbot.extractor;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class PdfTextExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfTextExtractor.class);

    public List<Document> extract(MultipartFile file) {
        List<Document> documents = new ArrayList<>();
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.pdf";

        try {
            byte[] bytes = file.getBytes();
            try (PDDocument pdDocument = Loader.loadPDF(bytes)) {
                int totalPages = pdDocument.getNumberOfPages();
                PDFTextStripper stripper = new PDFTextStripper();

                for (int page = 1; page <= totalPages; page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String text = stripper.getText(pdDocument).trim();

                    if (!text.isEmpty()) {
                        Map<String, Object> metadata = new HashMap<>();
                        metadata.put("source", filename);
                        metadata.put("page_number", page);
                        metadata.put("total_pages", totalPages);
                        metadata.put("content_type", "text");

                        documents.add(new Document(text, metadata));
                    }
                }
            }
            log.info("Extracted text from {} pages of PDF '{}'", documents.size(), filename);
        } catch (Exception e) {
            log.error("Error extracting text from PDF '{}': {}", filename, e.getMessage(), e);
            throw new RuntimeException("Failed to extract text from PDF", e);
        }

        return documents;
    }
}
