package com.chatbot.extraction;

import com.chatbot.ingestion.ContentDescriptor;
import com.chatbot.ingestion.IngestionSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Single-pass PDF extractor: text and tables from one PDDocument open.
 */
@Component
public class PdfExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfExtractor.class);
    private static final Pattern MULTI_COLUMN_PATTERN = Pattern.compile("\\S{2,}\\s{2,}\\S{2,}");

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.PDF;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        String filename = source.getFileName();
        List<Document> documents = new ArrayList<>();

        try (InputStream is = source.openStream();
             PDDocument pdDocument = Loader.loadPDF(is.readAllBytes())) {

            int totalPages = pdDocument.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            for (int page = 1; page <= totalPages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdDocument).trim();

                if (text.isEmpty()) {
                    continue;
                }

                // Text document for this page
                Map<String, Object> textMeta = new HashMap<>();
                textMeta.put("source", filename);
                textMeta.put("page_number", page);
                textMeta.put("total_pages", totalPages);
                textMeta.put("content_type", "text");
                documents.add(new Document(text, textMeta));

                // Best-effort table extraction
                String tableMarkdown = extractTableFromPage(text);
                if (tableMarkdown != null) {
                    Map<String, Object> tableMeta = new HashMap<>();
                    tableMeta.put("source", filename);
                    tableMeta.put("page_number", page);
                    tableMeta.put("content_type", "table");
                    tableMeta.put("is_table", true);
                    documents.add(new Document(tableMarkdown, tableMeta));
                }
            }

            log.info("Extracted {} documents from {} pages of PDF '{}'", documents.size(), totalPages, filename);
        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to extract PDF '{}': {}", filename, e.getMessage(), e);
            throw new DocumentExtractionException("Failed to extract PDF: " + filename, e);
        }

        return documents;
    }

    private String extractTableFromPage(String pageText) {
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
            String[] cols = tableLines.get(i).split("\\s{2,}|\\t|\\|");
            sb.append("| ");
            for (String col : cols) {
                if (!col.trim().isEmpty()) {
                    sb.append(col.trim()).append(" | ");
                }
            }
            sb.append("\n");

            if (i == 0) {
                sb.append("| ");
                for (String col : cols) {
                    if (!col.trim().isEmpty()) {
                        sb.append("--- | ");
                    }
                }
                sb.append("\n");
            }
        }

        return sb.toString();
    }
}
