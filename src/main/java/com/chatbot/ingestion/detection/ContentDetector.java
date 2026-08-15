package com.chatbot.ingestion.detection;

import com.chatbot.ingestion.source.IngestionSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;

/**
 * Determines the {@link ContentDescriptor} for an {@link IngestionSource} using URL
 * pattern, MIME type, and file extension (in that priority order).
 */
@Component
public class ContentDetector {

    private static final Logger log = LoggerFactory.getLogger(ContentDetector.class);

    public ContentDescriptor detect(IngestionSource source) {
        // 1. URL pattern check (highest priority — GitHub wiki)
        if (source.isUrlSource()) {
            URI uri = source.getSourceUri().orElseThrow();
            String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
            String path = uri.getPath() != null ? uri.getPath() : "";

            if (host.equals("github.com") || host.equals("www.github.com")) {
                if (path.contains("/wiki/")) {
                    log.debug("Detected GitHub wiki page: {}", uri);
                    return new ContentDescriptor(ContentDescriptor.Category.GITHUB_WIKI, "text/markdown", "md");
                }
            }

            if (host.equals("raw.githubusercontent.com") && path.contains("/wiki/")) {
                log.debug("Detected GitHub wiki raw content: {}", uri);
                return new ContentDescriptor(ContentDescriptor.Category.GITHUB_WIKI, "text/markdown", "md");
            }
        }

        // 2. MIME type check
        String mime = source.getContentType().toLowerCase();
        if (!mime.isEmpty()) {
            ContentDescriptor byMime = fromMimeType(mime);
            if (byMime.getCategory() != ContentDescriptor.Category.UNKNOWN) {
                return byMime;
            }
        }

        // 3. Extension fallback
        String ext = getExtension(source.getFileName());
        ContentDescriptor byExt = fromExtension(ext);
        if (byExt.getCategory() != ContentDescriptor.Category.UNKNOWN) {
            return byExt;
        }

        log.warn("Could not determine content type for: {} (mime: {})", source.getFileName(), mime);
        return new ContentDescriptor(ContentDescriptor.Category.UNKNOWN, mime, ext);
    }

    private ContentDescriptor fromMimeType(String mime) {
        if (mime.contains("application/pdf")) {
            return new ContentDescriptor(ContentDescriptor.Category.PDF, mime, "pdf");
        }
        if (mime.contains("text/csv")) {
            return new ContentDescriptor(ContentDescriptor.Category.CSV, mime, "csv");
        }
        if (mime.contains("text/html") || mime.contains("application/xhtml")) {
            return new ContentDescriptor(ContentDescriptor.Category.HTML, mime, "html");
        }
        if (mime.contains("text/markdown") || mime.contains("text/x-markdown")) {
            return new ContentDescriptor(ContentDescriptor.Category.TEXT, mime, "md");
        }
        if (mime.contains("application/json")) {
            return new ContentDescriptor(ContentDescriptor.Category.TEXT, mime, "json");
        }
        if (mime.contains("text/plain")) {
            return new ContentDescriptor(ContentDescriptor.Category.TEXT, mime, "txt");
        }
        if (mime.contains("text/xml") || mime.contains("application/xml")) {
            return new ContentDescriptor(ContentDescriptor.Category.TEXT, mime, "xml");
        }
        if (mime.contains("image/")) {
            String sub = mime.substring(mime.indexOf("image/") + 6).trim();
            int semi = sub.indexOf(';');
            if (semi != -1) sub = sub.substring(0, semi).trim();
            if (sub.equals("jpeg")) sub = "jpg";
            if (sub.equals("svg+xml")) sub = "svg";
            return new ContentDescriptor(ContentDescriptor.Category.IMAGE, mime, sub.isEmpty() ? "png" : sub);
        }
        return new ContentDescriptor(ContentDescriptor.Category.UNKNOWN, mime, "");
    }

    private ContentDescriptor fromExtension(String ext) {
        return switch (ext) {
            case "pdf" -> new ContentDescriptor(ContentDescriptor.Category.PDF, "", ext);
            case "csv", "tsv" -> new ContentDescriptor(ContentDescriptor.Category.CSV, "", ext);
            case "html", "htm" -> new ContentDescriptor(ContentDescriptor.Category.HTML, "", ext);
            case "md", "markdown" -> new ContentDescriptor(ContentDescriptor.Category.TEXT, "", ext);
            case "json" -> new ContentDescriptor(ContentDescriptor.Category.TEXT, "", ext);
            case "xml" -> new ContentDescriptor(ContentDescriptor.Category.TEXT, "", ext);
            case "txt", "log" -> new ContentDescriptor(ContentDescriptor.Category.TEXT, "", ext);
            case "jpg", "jpeg", "png", "gif", "bmp", "webp", "tiff", "svg" ->
                    new ContentDescriptor(ContentDescriptor.Category.IMAGE, "", ext.equals("jpeg") ? "jpg" : ext);
            default -> new ContentDescriptor(ContentDescriptor.Category.UNKNOWN, "", ext);
        };
    }

    private static String getExtension(String filename) {
        if (filename == null) return "";
        String trimmed = filename.trim();
        int dot = trimmed.lastIndexOf('.');
        return (dot == -1) ? "" : trimmed.substring(dot + 1).trim().toLowerCase();
    }
}
