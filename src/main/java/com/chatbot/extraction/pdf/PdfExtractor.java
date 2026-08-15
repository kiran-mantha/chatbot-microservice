package com.chatbot.extraction.pdf;

import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import com.chatbot.provider.ImageVisionProvider;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Single-pass PDF extractor: text, tables and embedded images (described via the
 * active {@link ImageVisionProvider}) from one PDDocument open.
 *
 * <p>Table extraction uses a best-effort text heuristic (spacing/pipe/tab patterns)
 * and tags results content_type=table so {@code ChunkService} splits them row-by-row;
 * scanned/vector-only tables are instead surfaced through the vision provider as
 * image descriptions.
 */
@Component
public class PdfExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfExtractor.class);
    private static final Pattern MULTI_COLUMN_PATTERN = Pattern.compile("\\S{2,}\\s{2,}\\S{2,}");

    private final ImageVisionProvider visionProvider;

    @Value("${chatbot.ingestion.pdf-image-analysis-enabled:true}")
    private boolean pdfImageAnalysisEnabled;

    @Value("${chatbot.ingestion.pdf-image-min-size-px:100}")
    private int pdfImageMinSizePx;

    @Value("${chatbot.ingestion.pdf-image-max-per-page:5}")
    private int pdfImageMaxPerPage;

    public PdfExtractor(ObjectProvider<ImageVisionProvider> visionProviderProvider) {
        // Profile-scoped: optional so PDF text/table extraction works even without a vision provider
        this.visionProvider = visionProviderProvider.getIfAvailable();
    }

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.PDF;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        return extract(source, null);
    }

    @Override
    public List<Document> extract(IngestionSource source, String imagePrompt) throws DocumentExtractionException {
        String filename = source.getFileName();
        List<Document> documents = new ArrayList<>();

        try (InputStream is = source.openStream();
             PDDocument pdDocument = Loader.loadPDF(is.readAllBytes())) {

            int totalPages = pdDocument.getNumberOfPages();

            for (int page = 1; page <= totalPages; page++) {
                PDPage pdPage = pdDocument.getPage(page - 1);

                // --- Text ---
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdDocument).trim();

                // --- Tabula Table Extraction ---
                List<Document> tabulaTables = extractTabulaTables(pdDocument, filename, page, totalPages);

                // --- Text with structured Markdown table formatting ---
                String formattedText = convertToMarkdownWithTables(text);
                if (!formattedText.isEmpty()) {
                    Map<String, Object> textMeta = new HashMap<>();
                    textMeta.put("source", filename);
                    textMeta.put("page_number", page);
                    textMeta.put("total_pages", totalPages);
                    textMeta.put("content_type", formattedText.contains("| ---") ? "table" : "text");
                    documents.add(new Document(formattedText, textMeta));
                } else {
                    log.info("No text on page {} of '{}' (image/scanned page?)", page, filename);
                }

                // If standalone tabula tables were extracted, add them as dedicated table documents
                documents.addAll(tabulaTables);

                // --- Embedded images described via vision ---
                if (pdfImageAnalysisEnabled && visionProvider != null) {
                    documents.addAll(extractPageImages(pdPage, filename, page, totalPages, imagePrompt));
                } else if (pdfImageAnalysisEnabled) {
                    log.warn("PDF image analysis enabled but no vision provider active for profile ... skipping embedded images");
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

    /**
     * Converts raw PDF page text into structured Markdown with headings and formatted tables.
     */
    public String convertToMarkdownWithTables(String pageText) {
        if (pageText == null || pageText.isBlank()) {
            return "";
        }

        List<String> lines = pageText.lines().map(String::trim).filter(l -> !l.isEmpty()).toList();
        StringBuilder sb = new StringBuilder();
        List<String> tableBuffer = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);

            // Check if section heading (e.g. "1. Project Overview", "5. Workforce Details")
            if (line.matches("^\\d+\\.\\s+.*$")) {
                flushTableBuffer(sb, tableBuffer);
                if (!sb.isEmpty()) sb.append("\n\n");
                sb.append("## ").append(line).append("\n");
                continue;
            }

            // Check if bullet point or narrative text
            if (line.startsWith("•") || line.startsWith("- ") || line.startsWith("* ") || line.startsWith("Note:") || line.length() > 140) {
                flushTableBuffer(sb, tableBuffer);
                sb.append(line).append("\n");
                continue;
            }

            // Check if line looks like a tabular row (already has pipe, tab, multiple spaces, or key-value pattern)
            if (isLikelyTableRow(line)) {
                tableBuffer.add(line);
            } else {
                flushTableBuffer(sb, tableBuffer);
                sb.append(line).append("\n");
            }
        }

        flushTableBuffer(sb, tableBuffer);
        return sb.toString().trim();
    }

    private boolean isLikelyTableRow(String line) {
        if (line.contains("|") || line.contains("\t") || MULTI_COLUMN_PATTERN.matcher(line).find()) {
            return true;
        }
        // Key-value or tabular row patterns (ending in numbers, dates, statuses, or standard column headers)
        return line.matches("(?i).*(Active|Operational|Completed|In Progress|Not Started|Resolved|Open|Normal|Maintenance Due|Available|High|Medium|Low|\\d+%|\\+91-\\d+|\\d+\\s*(sq\\.|m|Bags|MT|Nos|Cu\\.m|Meters)).*")
                || line.matches("(?i)^(Field|Role|Activity|Worker Type|ID|Date|Alert ID|Machine|Time|Material|Zone)\\s+.*");
    }

    private void flushTableBuffer(StringBuilder sb, List<String> tableBuffer) {
        if (tableBuffer.isEmpty()) return;

        if (tableBuffer.size() == 1 && !tableBuffer.get(0).contains("|") && !tableBuffer.get(0).contains("\t") && !MULTI_COLUMN_PATTERN.matcher(tableBuffer.get(0)).find()) {
            sb.append(tableBuffer.get(0)).append("\n");
            tableBuffer.clear();
            return;
        }

        // Format buffer into markdown table
        String headerLine = tableBuffer.get(0);
        List<String> headerCols = splitRow(headerLine);

        if (headerCols.size() < 2) {
            for (String l : tableBuffer) {
                sb.append(l).append("\n");
            }
            tableBuffer.clear();
            return;
        }

        sb.append("\n| ").append(String.join(" | ", headerCols)).append(" |\n");
        sb.append("| ");
        for (int c = 0; c < headerCols.size(); c++) {
            sb.append("--- | ");
        }
        sb.append("\n");

        for (int r = 1; r < tableBuffer.size(); r++) {
            String row = tableBuffer.get(r);
            List<String> cols = splitRowWithTargetCount(row, headerCols.size());
            sb.append("| ").append(String.join(" | ", cols)).append(" |\n");
        }
        sb.append("\n");
        tableBuffer.clear();
    }

    private List<String> splitRow(String row) {
        if (row.contains("|")) {
            return java.util.Arrays.stream(row.split("\\|"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
        if (row.contains("\t") || MULTI_COLUMN_PATTERN.matcher(row).find()) {
            return java.util.Arrays.stream(row.split("\\s{2,}|\\t"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
        // Fallback split by space if 2-3 words
        String[] words = row.split("\\s+");
        if (words.length >= 2 && words.length <= 4) {
            return java.util.Arrays.asList(words);
        }
        return List.of(row);
    }

    private List<String> splitRowWithTargetCount(String row, int targetCols) {
        if (row.contains("|")) {
            return splitRow(row);
        }
        String[] tokens = row.split("\\s{2,}|\\t");
        if (tokens.length == targetCols) {
            return java.util.Arrays.stream(tokens).map(String::trim).toList();
        }

        // Split by single spaces and greedily group into targetCols
        String[] words = row.split("\\s+");
        if (words.length == targetCols) {
            return java.util.Arrays.asList(words);
        }

        if (words.length > targetCols) {
            List<String> cols = new ArrayList<>();
            int wordsForFirstCol = words.length - (targetCols - 1);
            StringBuilder firstCol = new StringBuilder();
            for (int w = 0; w < wordsForFirstCol; w++) {
                if (w > 0) firstCol.append(" ");
                firstCol.append(words[w]);
            }
            cols.add(firstCol.toString());
            for (int w = wordsForFirstCol; w < words.length; w++) {
                cols.add(words[w]);
            }
            return cols;
        }

        // Less tokens than target cols
        List<String> cols = new ArrayList<>(java.util.Arrays.asList(words));
        while (cols.size() < targetCols) {
            cols.add("-");
        }
        return cols;
    }

    private List<Document> extractPageImages(PDPage page, String filename, int pageNumber, int totalPages, String imagePrompt) {
        List<Document> documents = new ArrayList<>();
        PDResources resources = page.getResources();

        if (resources == null) {
            return documents;
        }

        int imageIndex = 0;
        for (COSName name : resources.getXObjectNames()) {
            if (imageIndex >= pdfImageMaxPerPage) {
                log.debug("Reached max {} images per page on page {} of '{}'", pdfImageMaxPerPage, pageNumber, filename);
                break;
            }

            PDXObject xObject;
            try {
                xObject = resources.getXObject(name);
            } catch (Exception e) {
                log.warn("Skipping unreadable XObject on page {} of '{}': {}", pageNumber, filename, e.getMessage());
                continue;
            }

            if (!(xObject instanceof PDImageXObject image)) {
                continue;
            }

            try {
                BufferedImage bufferedImage = image.getImage();
                if (bufferedImage == null) {
                    log.debug("Skipping non-renderable image on page {} of '{}'", pageNumber, filename);
                    continue;
                }

                if (bufferedImage.getWidth() < pdfImageMinSizePx || bufferedImage.getHeight() < pdfImageMinSizePx) {
                    log.debug("Skipping small image ({}x{}) on page {} of '{}'",
                            bufferedImage.getWidth(), bufferedImage.getHeight(), pageNumber, filename);
                    continue;
                }

                imageIndex++;

                byte[] pngBytes;
                try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    ImageIO.write(bufferedImage, "png", baos);
                    pngBytes = baos.toByteArray();
                }

                if (pngBytes.length == 0) {
                    log.warn("PNG conversion produced empty bytes on page {} of '{}'", pageNumber, filename);
                    continue;
                }

                String imageLabel = String.format("%s_page%d_img%d.png", stripExtension(filename), pageNumber, imageIndex);
                String description = visionProvider.describeImage(pngBytes, imageLabel, imagePrompt);

                if (description == null || description.isBlank()) {
                    log.warn("Vision returned blank description on page {} of '{}'", pageNumber, filename);
                    continue;
                }

                Map<String, Object> imageMeta = new HashMap<>();
                imageMeta.put("source", filename);
                imageMeta.put("page_number", pageNumber);
                imageMeta.put("total_pages", totalPages);
                imageMeta.put("image_index", imageIndex);
                imageMeta.put("content_type", "image_description");
                imageMeta.put("image_width", bufferedImage.getWidth());
                imageMeta.put("image_height", bufferedImage.getHeight());

                documents.add(new Document(description, imageMeta));
                log.info("Described embedded image ({}x{}) on page {} of '{}'",
                        bufferedImage.getWidth(), bufferedImage.getHeight(), pageNumber, filename);

            } catch (DocumentExtractionException e) {
                log.warn("Skipping embedded image on page {} of '{}': {}", pageNumber, filename, e.getMessage());
            } catch (Exception e) {
                log.warn("Failed to process embedded image on page {} of '{}': {}",
                        pageNumber, filename, e.getMessage());
            }
        }

        return documents;
    }

    /**
     * Extracts tables using Tabula (Lattice + Stream extraction) and converts to Markdown tables.
     */
    private List<Document> extractTabulaTables(PDDocument pdDocument, String filename, int pageNumber, int totalPages) {
        List<Document> tableDocs = new ArrayList<>();
        try {
            technology.tabula.ObjectExtractor oe = new technology.tabula.ObjectExtractor(pdDocument);
            technology.tabula.Page page = oe.extract(pageNumber);
            if (page == null) return tableDocs;

            // 1. Try Lattice / Spreadsheet algorithm (ruling lines / bordered tables)
            technology.tabula.extractors.SpreadsheetExtractionAlgorithm sea = new technology.tabula.extractors.SpreadsheetExtractionAlgorithm();
            List<technology.tabula.Table> tables = sea.extract(page);

            // 2. Fallback to Stream / Basic algorithm (whitespace spacing)
            if (tables == null || tables.isEmpty()) {
                technology.tabula.extractors.BasicExtractionAlgorithm bea = new technology.tabula.extractors.BasicExtractionAlgorithm();
                tables = bea.extract(page);
            }

            if (tables == null || tables.isEmpty()) {
                return tableDocs;
            }

            for (technology.tabula.Table table : tables) {
                String md = convertTabulaTableToMarkdown(table);
                if (md != null && !md.isBlank()) {
                    Map<String, Object> tableMeta = new HashMap<>();
                    tableMeta.put("source", filename);
                    tableMeta.put("page_number", pageNumber);
                    tableMeta.put("total_pages", totalPages);
                    tableMeta.put("content_type", "table");
                    tableMeta.put("is_table", true);
                    tableMeta.put("table_extraction_mode", "tabula");
                    tableDocs.add(new Document(md, tableMeta));
                }
            }
        } catch (Exception e) {
            log.debug("Tabula table extraction notice on page {} of '{}': {}", pageNumber, filename, e.getMessage());
        }
        return tableDocs;
    }

    private String convertTabulaTableToMarkdown(technology.tabula.Table table) {
        List<List<technology.tabula.RectangularTextContainer>> rows = table.getRows();
        if (rows == null || rows.size() < 2) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        List<technology.tabula.RectangularTextContainer> headerRow = rows.get(0);

        int numCols = headerRow.size();
        if (numCols < 2) return null;

        sb.append("| ");
        for (technology.tabula.RectangularTextContainer cell : headerRow) {
            String text = cell.getText().replace("\r", " ").replace("\n", " ").trim();
            sb.append(text.isEmpty() ? "-" : text).append(" | ");
        }
        sb.append("\n| ");
        for (int i = 0; i < numCols; i++) {
            sb.append("--- | ");
        }
        sb.append("\n");

        for (int r = 1; r < rows.size(); r++) {
            List<technology.tabula.RectangularTextContainer> row = rows.get(r);
            sb.append("| ");
            for (int c = 0; c < numCols; c++) {
                String text = (c < row.size()) ? row.get(c).getText().replace("\r", " ").replace("\n", " ").trim() : "-";
                sb.append(text.isEmpty() ? "-" : text).append(" | ");
            }
            sb.append("\n");
        }

        return sb.toString().trim();
    }

    private String stripExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        return idx > 0 ? filename.substring(0, idx) : filename;
    }
}
