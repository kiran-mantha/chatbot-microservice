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
import java.util.regex.Pattern;

@Component
public class PdfTableExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfTableExtractor.class);
    private static final Pattern MULTI_COLUMN_PATTERN = Pattern.compile("\\S{2,}\\s{2,}\\S{2,}");

    public List<Document> extract(MultipartFile file) {
        List<Document> tableDocuments = new ArrayList<>();
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.pdf";

        try {
            byte[] bytes = file.getBytes();
            try (PDDocument pdDocument = Loader.loadPDF(bytes)) {
                int totalPages = pdDocument.getNumberOfPages();
                PDFTextStripper stripper = new PDFTextStripper();

                for (int page = 1; page <= totalPages; page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String pageText = stripper.getText(pdDocument);
                    String markdownTable = extractMarkdownTablesFromPage(pageText);

                    if (markdownTable != null && !markdownTable.trim().isEmpty()) {
                        Map<String, Object> metadata = new HashMap<>();
                        metadata.put("source", filename);
                        metadata.put("page_number", page);
                        metadata.put("content_type", "table");
                        metadata.put("is_table", true);

                        tableDocuments.add(new Document(markdownTable, metadata));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Table extraction skipped/failed for PDF '{}': {}", filename, e.getMessage());
        }

        return tableDocuments;
    }

    private String extractMarkdownTablesFromPage(String pageText) {
        if (pageText == null || pageText.isEmpty()) return null;

        String[] lines = pageText.split("\r?\n");
        List<String> tableLines = new ArrayList<>();

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.contains("\t") || MULTI_COLUMN_PATTERN.matcher(trimmed).find() || trimmed.contains(" | ")) {
                tableLines.add(trimmed);
            }
        }

        if (tableLines.size() < 2) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("### Extracted Table Data\n\n");

        for (int i = 0; i < tableLines.size(); i++) {
            String line = tableLines.get(i);
            String[] cols = line.split("\\s{2,}|\t|\\|");
            sb.append("| ");
            for (String col : cols) {
                if (!col.trim().isEmpty()) {
                    sb.append(col.trim()).append(" | ");
                }
            }
            sb.append("\n");

            if (i == 0) {
                sb.append("| ");
                for (int c = 0; c < cols.length; c++) {
                    if (!cols[c].trim().isEmpty()) {
                        sb.append("--- | ");
                    }
                }
                sb.append("\n");
            }
        }

        return sb.toString();
    }
}
