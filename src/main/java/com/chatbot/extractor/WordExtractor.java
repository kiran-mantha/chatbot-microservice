package com.chatbot.extractor;

import org.apache.poi.xwpf.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class WordExtractor implements DocumentExtractor {

    private static final Logger log = LoggerFactory.getLogger(WordExtractor.class);

    @Override
    public boolean supports(String fileExtension) {
        return "docx".equalsIgnoreCase(fileExtension) || "doc".equalsIgnoreCase(fileExtension);
    }

    @Override
    public List<Document> extract(MultipartFile file) {
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.docx";
        log.info("WordExtractor extracting content from file: {}", filename);
        List<Document> documents = new ArrayList<>();

        try (InputStream is = file.getInputStream(); XWPFDocument docx = new XWPFDocument(is)) {
            // 1. Extract Paragraphs
            StringBuilder textBuilder = new StringBuilder();
            for (XWPFParagraph p : docx.getParagraphs()) {
                String text = p.getText().trim();
                if (!text.isEmpty()) {
                    textBuilder.append(text).append("\n");
                }
            }

            if (textBuilder.length() > 0) {
                Map<String, Object> textMetadata = new HashMap<>();
                textMetadata.put("source", filename);
                textMetadata.put("content_type", "word_text");
                documents.add(new Document(textBuilder.toString(), textMetadata));
            }

            // 2. Extract Tables
            int tableIdx = 1;
            for (XWPFTable table : docx.getTables()) {
                StringBuilder tableBuilder = new StringBuilder();
                tableBuilder.append("### Word Table ").append(tableIdx++).append("\n\n");

                List<XWPFTableRow> rows = table.getRows();
                for (int i = 0; i < rows.size(); i++) {
                    XWPFTableRow row = rows.get(i);
                    tableBuilder.append("| ");
                    for (XWPFTableCell cell : row.getTableCells()) {
                        tableBuilder.append(cell.getText().trim().replaceAll("\n", " ")).append(" | ");
                    }
                    tableBuilder.append("\n");

                    if (i == 0) {
                        tableBuilder.append("| ");
                        for (int c = 0; c < row.getTableCells().size(); c++) {
                            tableBuilder.append("--- | ");
                        }
                        tableBuilder.append("\n");
                    }
                }

                Map<String, Object> tableMetadata = new HashMap<>();
                tableMetadata.put("source", filename);
                tableMetadata.put("content_type", "word_table");
                tableMetadata.put("is_table", true);
                documents.add(new Document(tableBuilder.toString(), tableMetadata));
            }

            log.info("WordExtractor created {} Document units from '{}'", documents.size(), filename);
        } catch (Exception e) {
            log.error("Failed to extract content from Word document '{}': {}", filename, e.getMessage(), e);
            throw new RuntimeException("Word document extraction failed", e);
        }

        return documents;
    }
}
