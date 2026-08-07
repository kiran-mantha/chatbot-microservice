package com.chatbot.extractor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

@Component
public class PdfExtractor implements DocumentExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfExtractor.class);

    private final PdfTextExtractor pdfTextExtractor;
    private final PdfTableExtractor pdfTableExtractor;

    public PdfExtractor(PdfTextExtractor pdfTextExtractor, PdfTableExtractor pdfTableExtractor) {
        this.pdfTextExtractor = pdfTextExtractor;
        this.pdfTableExtractor = pdfTableExtractor;
    }

    @Override
    public boolean supports(String fileExtension) {
        return "pdf".equalsIgnoreCase(fileExtension);
    }

    @Override
    public List<Document> extract(MultipartFile file) {
        log.info("PdfExtractor orchestrating extraction for file: {}", file.getOriginalFilename());
        List<Document> docs = new ArrayList<>();

        docs.addAll(pdfTextExtractor.extract(file));
        docs.addAll(pdfTableExtractor.extract(file));

        log.info("PdfExtractor completed: generated total {} Document units", docs.size());
        return docs;
    }
}
