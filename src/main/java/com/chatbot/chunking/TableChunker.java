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

/**
 * Splits markdown table documents row-by-row while guaranteeing that every chunk
 * carries a full header row so the column context is never lost.
 *
 * <p>Splitting rules:
 * <ul>
 *   <li>Tables are atomic up to {@code maxTokensPerChunk} characters.</li>
 *   <li>When a table exceeds the ceiling, it is split at row boundaries only.</li>
 *   <li>The header block (row 0 + separator row if present) is prepended to every chunk.</li>
 *   <li>A single oversized row is emitted as its own chunk rather than split mid-row.</li>
 * </ul>
 */
@Component
public class TableChunker implements ChunkStrategy {

    private static final Logger log = LoggerFactory.getLogger(TableChunker.class);

    @Value("${chatbot.rag.max-tokens-per-chunk:2048}")
    private int maxTokensPerChunk = 2048;

    @Override
    public boolean supports(Document document) {
        String type = (String) document.getMetadata().getOrDefault("content_type", "");
        return "table".equals(type) || "csv_table".equals(type);
    }

    @Override
    public List<Document> chunk(Document document) {
        String content = document.getContent();
        if (content == null || content.trim().isEmpty()) {
            return List.of();
        }

        String[] rows = content.split("\n");
        if (rows.length <= 1) {
            return List.of(withMeta(document, content, 0));
        }

        // Determine header block: row[0] is header; row[1] may be --- separator
        final String headerBlock;
        final int dataStart;
        if (rows.length > 1 && rows[1].contains("---")) {
            headerBlock = rows[0] + "\n" + rows[1] + "\n";
            dataStart = 2;
        } else {
            headerBlock = rows[0] + "\n";
            dataStart = 1;
        }

        if (dataStart >= rows.length) {
            // Header only — emit as single chunk
            return List.of(withMeta(document, content.trim(), 0));
        }

        List<Document> result = new ArrayList<>();
        StringBuilder current = new StringBuilder(headerBlock);
        int chunkIdx = 0;

        for (int i = dataStart; i < rows.length; i++) {
            String row = rows[i];
            boolean wouldExceed = current.length() + row.length() + 1 > maxTokensPerChunk;
            boolean hasDataRows = current.length() > headerBlock.length();

            if (wouldExceed && hasDataRows) {
                result.add(withMeta(document, current.toString().trim(), chunkIdx++));
                current = new StringBuilder(headerBlock);
            }

            current.append(row).append("\n");
        }

        // Flush remaining
        String remaining = current.toString().trim();
        if (remaining.length() > headerBlock.trim().length()) {
            result.add(withMeta(document, remaining, chunkIdx));
        }

        // Set prev/next chunk indices
        for (int i = 0; i < result.size(); i++) {
            Map<String, Object> meta = new HashMap<>(result.get(i).getMetadata());
            if (i > 0) meta.put("prev_chunk_index", i - 1);
            if (i < result.size() - 1) meta.put("next_chunk_index", i + 1);
            result.set(i, new Document(result.get(i).getContent(), meta));
        }

        log.info("TableChunker: split table doc into {} chunks (source: {})",
                result.size(), document.getMetadata().getOrDefault("source", "?"));
        return result;
    }

    private Document withMeta(Document source, String content, int chunkIndex) {
        Map<String, Object> meta = new HashMap<>(source.getMetadata());
        meta.put("chunk_index", chunkIndex);
        meta.put("element_type", meta.getOrDefault("content_type", "table"));
        meta.putIfAbsent("section_title", "");
        return new Document(content, meta);
    }
}
