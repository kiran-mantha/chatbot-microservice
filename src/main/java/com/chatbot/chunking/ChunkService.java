package com.chatbot.chunking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Orchestrates document chunking by delegating to the first matching {@link ChunkStrategy}.
 *
 * <p>Strategy resolution order is determined by Spring's bean ordering.
 * {@link TableChunker} handles table/csv_table content types.
 * {@link SemanticChunker} handles everything else (text, html, wiki, image descriptions).
 *
 * <p><strong>Chunking philosophy:</strong> context integrity over size limits.
 * No fixed character window is used. Section boundaries are honoured first;
 * sentence boundaries are used only when a section overflows the token ceiling.
 */
@Service
public class ChunkService {

    private static final Logger log = LoggerFactory.getLogger(ChunkService.class);

    private final List<ChunkStrategy> strategies;

    public ChunkService(List<ChunkStrategy> strategies) {
        this.strategies = strategies;
    }

    /**
     * Chunk all extracted documents using the appropriate strategy per document.
     *
     * @param documents raw extracted documents from an extractor
     * @return ordered list of chunks ready for embedding; never null
     */
    public List<Document> chunk(List<Document> documents) {
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }

        List<Document> all = new ArrayList<>();
        for (Document doc : documents) {
            ChunkStrategy strategy = strategies.stream()
                    .filter(s -> s.supports(doc))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "No ChunkStrategy found for content_type: "
                            + doc.getMetadata().getOrDefault("content_type", "unknown")));

            List<Document> chunks = strategy.chunk(doc);
            all.addAll(chunks);
        }

        for (int i = 0; i < all.size(); i++) {
            Document c = all.get(i);
            Map<String, Object> meta = new HashMap<>(c.getMetadata());
            meta.put("chunk_index", i);
            if (i > 0) {
                meta.put("prev_chunk_index", i - 1);
            } else {
                meta.remove("prev_chunk_index");
            }
            if (i < all.size() - 1) {
                meta.put("next_chunk_index", i + 1);
            } else {
                meta.remove("next_chunk_index");
            }
            all.set(i, new Document(c.getContent(), meta));
        }

        log.info("ChunkService: {} input docs → {} chunks", documents.size(), all.size());
        return all;
    }
}
