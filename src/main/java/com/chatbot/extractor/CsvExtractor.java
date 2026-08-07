package com.chatbot.extractor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class CsvExtractor implements DocumentExtractor {

    private static final Logger log = LoggerFactory.getLogger(CsvExtractor.class);

    @Override
    public boolean supports(String fileExtension) {
        return "csv".equalsIgnoreCase(fileExtension);
    }

    @Override
    public List<Document> extract(MultipartFile file) {
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "data.csv";
        log.info("CsvExtractor extracting content from file: {}", filename);
        List<Document> documents = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder tableBuilder = new StringBuilder();
            tableBuilder.append("### CSV Data Table: ").append(filename).append("\n\n");

            String line;
            int lineIdx = 0;
            int colCount = 0;

            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                // Split by comma or tab (respecting basic quotes if present)
                String[] cols = parseCsvLine(trimmed);
                if (cols.length == 0) continue;

                tableBuilder.append("| ");
                for (String col : cols) {
                    tableBuilder.append(col.trim()).append(" | ");
                }
                tableBuilder.append("\n");

                if (lineIdx == 0) {
                    colCount = cols.length;
                    tableBuilder.append("| ");
                    for (int c = 0; c < colCount; c++) {
                        tableBuilder.append("--- | ");
                    }
                    tableBuilder.append("\n");
                }

                lineIdx++;
            }

            if (lineIdx > 0) {
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("source", filename);
                metadata.put("content_type", "csv_table");
                metadata.put("is_table", true);
                documents.add(new Document(tableBuilder.toString(), metadata));
            }

            log.info("CsvExtractor processed {} lines into Markdown table for '{}'", lineIdx, filename);
        } catch (Exception e) {
            log.error("Failed to extract CSV content from file '{}': {}", filename, e.getMessage(), e);
            throw new RuntimeException("CSV document extraction failed", e);
        }

        return documents;
    }

    private String[] parseCsvLine(String line) {
        if (line.contains("\t")) {
            return line.split("\t");
        }
        // Basic CSV regex split taking care of quoted values
        return line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
    }
}
