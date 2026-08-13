package com.chatbot.extraction.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Strips boilerplate from HTML and produces clean, chunking-friendly text.
 * <p>
 * Handles: script/style removal, comment removal, tag stripping, whitespace
 * normalization, heading preservation. Used by both uploaded-HTML and
 * web-sourced content.
 */
@Component
public class HtmlCleaner {

    private static final Logger log = LoggerFactory.getLogger(HtmlCleaner.class);

    private static final Pattern SCRIPT_PATTERN = Pattern.compile("<script[\\s\\S]*?</script>", Pattern.CASE_INSENSITIVE);
    private static final Pattern STYLE_PATTERN = Pattern.compile("<style[\\s\\S]*?</style>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMENT_PATTERN = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern HEADING_PATTERN = Pattern.compile("<h([1-6])[\\s\\S]*?</h\\1>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");

    /**
     * Convert HTML to clean plain text. Headings are preserved with a marker.
     */
    public String clean(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }

        String text = html;

        // Remove scripts, styles, comments
        text = SCRIPT_PATTERN.matcher(text).replaceAll("");
        text = STYLE_PATTERN.matcher(text).replaceAll("");
        text = COMMENT_PATTERN.matcher(text).replaceAll("");

        // Convert headings to text markers before stripping tags
        text = HEADING_PATTERN.matcher(text).replaceAll(matchResult -> {
            int level = Integer.parseInt(matchResult.group(1));
            String headingText = TAG_PATTERN.matcher(matchResult.group()).replaceAll("").trim();
            return "\n" + "#".repeat(level) + " " + headingText + "\n";
        });

        // Strip remaining tags
        text = TAG_PATTERN.matcher(text).replaceAll(" ");

        // Decode common entities
        text = text.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"");

        // Normalize whitespace
        text = MULTI_WHITESPACE.matcher(text).replaceAll(" ").trim();

        return text;
    }
}
