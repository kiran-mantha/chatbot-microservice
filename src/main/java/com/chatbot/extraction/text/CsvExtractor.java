package com.chatbot.extraction.text;

import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Extracts CSV/TSV files into a single markdown table document.
 * Caps at {@code chatbot.ingestion.csv-max-rows} rows to avoid oversized single documents.
 */
@Component
public class CsvExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(CsvExtractor.class);

    private int maxRows = 10000;

    @Value("${chatbot.ingestion.csv-max-rows}")
    public void setMaxRows(int maxRows) {
        this.maxRows = maxRows;
    }

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.CSV;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        String filename = source.getFileName();
        log.info("CsvExtractor extracting content from file: {}", filename);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.openStream(), StandardCharsets.UTF_8))) {

            StringBuilder tableBuilder = new StringBuilder();
            tableBuilder.append("### CSV Data Table: ").append(filename).append("\n\n");

            String line;
            int lineIdx = 0;
            int colCount = 0;

            while ((line = reader.readLine()) != null) {
                if (lineIdx >= maxRows) {
                    tableBuilder.append("\n... (truncated at ").append(maxRows).append(" rows)\n");
                    break;
                }

                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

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

            if (lineIdx == 0) {
                throw new DocumentExtractionException("CSV file is empty: " + filename);
            }

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", filename);
            metadata.put("content_type", "csv_table");
            metadata.put("is_table", true);

            log.info("CsvExtractor processed {} lines into markdown table for '{}'", lineIdx, filename);
            return List.of(new Document(tableBuilder.toString(), metadata));

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to extract CSV '{}': {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException("CSV extraction failed: " + filename, e);
        }
    }

    private String[] parseCsvLine(String line) {
        if (line.contains("\t")) {
            return line.split("\t");
        }
        return line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
    }
}
