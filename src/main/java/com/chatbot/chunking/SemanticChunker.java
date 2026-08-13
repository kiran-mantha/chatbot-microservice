package com.chatbot.chunking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Structure-aware semantic chunker that respects section and sentence boundaries.
 *
 * <p>Strategy (in order of priority):
 * <ol>
 *   <li>Split on Markdown/detected heading lines ({@code # H1}, {@code ## H2}, etc.).
 *       Each heading introduces a new section chunk. The heading text is stored in
 *       {@code section_title} metadata.</li>
 *   <li>When a section exceeds {@code max-tokens-per-chunk}, overflow is split only
 *       at sentence boundaries ({@code .}, {@code ?}, {@code !} followed by whitespace
 *       or end of string) — never mid-word or mid-sentence.</li>
 *   <li>Sub-chunks of a split section carry {@code parent_chunk_index} linking back to
 *       their parent section's first chunk index.</li>
 * </ol>
 *
 * <p>This chunker handles generic text and markdown documents.
 * Table documents are routed to {@link TableChunker} instead.
 */
@Component
public class SemanticChunker implements ChunkStrategy {

    private static final Logger log = LoggerFactory.getLogger(SemanticChunker.class);

    /** Matches Markdown headings: # H1, ## H2, ### H3, #### H4 */
    private static final Pattern HEADING_PATTERN = Pattern.compile(
            "^(#{1,4})\\s+(.+)$", Pattern.MULTILINE);

    /**
     * Sentence-ending punctuation followed by whitespace or end-of-string.
     * We split AFTER the punctuation, keeping it with the preceding sentence.
     */
    private static final Pattern SENTENCE_BOUNDARY = Pattern.compile(
            "(?<=[.?!])\\s+");

    @Value("${chatbot.rag.max-tokens-per-chunk:2048}")
    private int maxTokensPerChunk = 2048;

    @Override
    public boolean supports(Document document) {
        String type = (String) document.getMetadata().getOrDefault("content_type", "text");
        // Handle text, html, github_wiki, image_description, and unknown types
        return !"table".equals(type) && !"csv_table".equals(type);
    }

    @Override
    public List<Document> chunk(Document document) {
        String content = document.getContent();
        if (content == null || content.isBlank()) {
            return List.of();
        }

        List<Section> sections = splitIntoSections(content);
        List<Document> result = new ArrayList<>();
        int globalChunkIndex = 0;

        for (Section section : sections) {
            List<String> textParts = fitToMaxTokens(section.body);
            int parentChunkIndex = (textParts.size() > 1) ? globalChunkIndex : -1;

            for (int i = 0; i < textParts.size(); i++) {
                String part = textParts.get(i).trim();
                if (part.isEmpty()) continue;

                Map<String, Object> meta = new HashMap<>(document.getMetadata());
                meta.put("chunk_index", globalChunkIndex);
                meta.put("section_title", section.heading);
                meta.put("element_type", meta.getOrDefault("content_type", "text"));

                if (parentChunkIndex >= 0 && i > 0) {
                    // Sub-chunk — link back to parent section opener
                    meta.put("parent_chunk_index", parentChunkIndex);
                }

                result.add(new Document(part, meta));
                globalChunkIndex++;
            }
        }

        // Link prev/next chunk indices (lightweight in-memory pass)
        for (int i = 0; i < result.size(); i++) {
            Map<String, Object> meta = new HashMap<>(result.get(i).getMetadata());
            if (i > 0) meta.put("prev_chunk_index", i - 1);
            if (i < result.size() - 1) meta.put("next_chunk_index", i + 1);
            result.set(i, new Document(result.get(i).getContent(), meta));
        }

        log.info("SemanticChunker: {} sections → {} chunks (source: {})",
                sections.size(), result.size(),
                document.getMetadata().getOrDefault("source", "?"));
        return result;
    }

    // -------------------------------------------------------------------------
    // Section splitting
    // -------------------------------------------------------------------------

    /**
     * Splits the full document text into logical sections bounded by headings.
     * Content before the first heading becomes an unnamed preamble section.
     */
    private List<Section> splitIntoSections(String text) {
        List<Section> sections = new ArrayList<>();
        String[] lines = text.split("\\r?\\n", -1);

        String currentHeading = "";
        StringBuilder currentBody = new StringBuilder();

        for (String line : lines) {
            java.util.regex.Matcher m = HEADING_PATTERN.matcher(line);
            if (m.matches()) {
                // Flush current section before starting a new one
                if (!currentBody.isEmpty()) {
                    sections.add(new Section(currentHeading, currentBody.toString().trim()));
                    currentBody.setLength(0);
                }
                currentHeading = m.group(2).trim();
            } else {
                currentBody.append(line).append("\n");
            }
        }

        // Flush final section
        if (!currentBody.isEmpty()) {
            sections.add(new Section(currentHeading, currentBody.toString().trim()));
        }

        if (sections.isEmpty()) {
            // No headings found — treat whole doc as one section
            sections.add(new Section("", text.trim()));
        }

        return sections;
    }

    // -------------------------------------------------------------------------
    // Token-ceiling overflow splitting at sentence boundaries
    // -------------------------------------------------------------------------

    /**
     * Splits a section body into one or more parts that each fit within
     * {@code maxTokensPerChunk} characters (using char count as a proxy for tokens).
     * Splits only at sentence boundaries.
     */
    private List<String> fitToMaxTokens(String body) {
        if (body.length() <= maxTokensPerChunk) {
            return List.of(body);
        }

        // Split into sentences first
        String[] sentences = SENTENCE_BOUNDARY.split(body);
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String sentence : sentences) {
            String s = sentence.trim();
            if (s.isEmpty()) continue;

            if (current.length() + s.length() + 1 > maxTokensPerChunk && !current.isEmpty()) {
                parts.add(current.toString().trim());
                current.setLength(0);
            }

            if (current.length() > 0) current.append(" ");
            current.append(s);
        }

        if (!current.isEmpty()) {
            parts.add(current.toString().trim());
        }

        return parts.isEmpty() ? List.of(body) : parts;
    }

    // -------------------------------------------------------------------------
    // Internal model
    // -------------------------------------------------------------------------

    private record Section(String heading, String body) {}
}
