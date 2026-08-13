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
        String filename = source.getFileName();
        List<Document> documents = new ArrayList<>();

        try (InputStream is = source.openStream();
             PDDocument pdDocument = Loader.loadPDF(is.readAllBytes())) {

            int totalPages = pdDocument.getNumberOfPages();

            for (int page = 1; page <= totalPages; page++) {
                PDPage pdPage = pdDocument.getPage(page - 1);

                // --- Text ---
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdDocument).trim();

                if (!text.isEmpty()) {
                    Map<String, Object> textMeta = new HashMap<>();
                    textMeta.put("source", filename);
                    textMeta.put("page_number", page);
                    textMeta.put("total_pages", totalPages);
                    textMeta.put("content_type", "text");
                    documents.add(new Document(text, textMeta));
                } else {
                    log.info("No text on page {} of '{}' (image/scanned page?)", page, filename);
                }

                // --- Tables (text-based heuristic; chunked row-by-row via ChunkService) ---
                documents.addAll(extractPageTables(page, totalPages, filename, text));

                // --- Embedded images described via vision ---
                if (pdfImageAnalysisEnabled && visionProvider != null) {
                    documents.addAll(extractPageImages(pdPage, filename, page, totalPages));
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
     * Detect table rows from page text (tabs, wide word gaps, or pipes) and convert
     * them to a markdown table. Returns null when no plausible table is found.
     */
    private String extractTableFromPage(String pageText) {
        if (pageText == null || pageText.isEmpty()) {
            return null;
        }
        List<String> tableLines = new ArrayList<>();
        for (String line : pageText.lines().toList()) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.contains("\t") || MULTI_COLUMN_PATTERN.matcher(trimmed).find() || trimmed.contains(" | ")) {
                tableLines.add(trimmed);
            }
        }

        if (tableLines.size() < 2) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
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

    private List<Document> extractPageTables(int pageNumber, int totalPages, String filename, String pageText) {
        List<Document> tables = new ArrayList<>();
        String markdown = extractTableFromPage(pageText);
        if (markdown != null) {
            Map<String, Object> tableMeta = new HashMap<>();
            tableMeta.put("source", filename);
            tableMeta.put("page_number", pageNumber);
            tableMeta.put("total_pages", totalPages);
            tableMeta.put("content_type", "table");
            tableMeta.put("is_table", true);
            tableMeta.put("table_extraction_mode", "heuristic");
            tables.add(new Document(markdown, tableMeta));
        }
        return tables;
    }

    private List<Document> extractPageImages(PDPage page, String filename, int pageNumber, int totalPages) {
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
                String description = visionProvider.describeImage(pngBytes, imageLabel);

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

    private String stripExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        return idx > 0 ? filename.substring(0, idx) : filename;
    }
}
