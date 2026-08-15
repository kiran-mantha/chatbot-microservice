package com.chatbot.retrieval;

import com.chatbot.entity.DocumentChunkEntity;
import com.chatbot.repository.DocumentChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Expands retrieved chunks with their structural neighbors to give the LLM
 * broader, coherent context rather than isolated fragments.
 *
 * <p><strong>Expansion strategy:</strong>
 * <ol>
 *   <li><strong>Neighbor expansion</strong> — fetch prev and next chunk
 *       (same document, adjacent chunk_index) for each retrieved chunk.</li>
 *   <li><strong>Parent expansion</strong> — if a chunk has a {@code parent_id},
 *       fetch the parent section opener (provides the heading + opening sentences).</li>
 *   <li><strong>Deduplication</strong> — merge overlapping fetches; preserve
 *       retrieved-chunk ordering as primary ordering signal.</li>
 * </ol>
 */
@Service
public class ContextExpansionService {

    private static final Logger log = LoggerFactory.getLogger(ContextExpansionService.class);

    private final DocumentChunkRepository chunkRepository;

    public ContextExpansionService(DocumentChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    /**
     * Expand the retrieved chunk list with neighbors and parent sections.
     *
     * @param retrieved the reranked retrieved documents
     * @return expanded list with neighbor/parent chunks appended (deduplicated)
     */
    public List<Document> expand(List<Document> retrieved) {
        if (retrieved == null || retrieved.isEmpty()) {
            return retrieved;
        }

        // Use a LinkedHashMap to preserve insert order and deduplicate by chunk key
        Map<String, Document> seen = new LinkedHashMap<>();

        // Seed with retrieved documents (these take priority)
        for (Document doc : retrieved) {
            String key = chunkKey(doc);
            seen.put(key, doc);
        }

        // Expand each retrieved chunk
        for (Document doc : retrieved) {
            Map<String, Object> meta = doc.getMetadata();
            Object docIdObj = meta.get("document_id");
            Object chunkIdxObj = meta.get("chunk_index");

            if (docIdObj == null || chunkIdxObj == null) continue;

            try {
                Long documentId = Long.parseLong(docIdObj.toString());
                int chunkIndex = Integer.parseInt(chunkIdxObj.toString());

                // Expand: prev neighbor
                Object prevIdxObj = meta.get("prev_chunk_index");
                if (prevIdxObj != null) {
                    int prevIdx = Integer.parseInt(prevIdxObj.toString());
                    addExpanded(seen, documentId, prevIdx);
                }

                // Expand: next neighbor
                Object nextIdxObj = meta.get("next_chunk_index");
                if (nextIdxObj != null) {
                    int nextIdx = Integer.parseInt(nextIdxObj.toString());
                    addExpanded(seen, documentId, nextIdx);
                }

                // Expand: parent section opener
                Object parentIdxObj = meta.get("parent_chunk_index");
                if (parentIdxObj != null) {
                    int parentIdx = Integer.parseInt(parentIdxObj.toString());
                    addExpanded(seen, documentId, parentIdx);
                }

            } catch (NumberFormatException e) {
                log.debug("Skipping context expansion for chunk with non-numeric metadata: {}", e.getMessage());
            }
        }

        List<Document> expanded = new ArrayList<>(seen.values());
        log.debug("ContextExpansion: {} retrieved → {} expanded chunks", retrieved.size(), expanded.size());
        return expanded;
    }

    /**
     * Fetch a chunk by document ID + chunk index and add it to the seen map if not already present.
     */
    private void addExpanded(Map<String, Document> seen, Long documentId, int chunkIndex) {
        String key = documentId + ":" + chunkIndex;
        if (seen.containsKey(key)) return;

        chunkRepository.findByDocumentIdAndChunkIndex(documentId, chunkIndex)
                .ifPresent(entity -> {
                    Map<String, Object> meta = new HashMap<>();
                    meta.put("document_id", entity.getDocumentId().toString());
                    meta.put("chunk_index", entity.getChunkIndex());
                    meta.put("section_title", entity.getSectionTitle() != null ? entity.getSectionTitle() : "");
                    meta.put("element_type", entity.getElementType() != null ? entity.getElementType() : "text");
                    meta.put("source", "expanded_context");
                    seen.put(key, new Document(entity.getContent(), meta));
                });
    }

    private String chunkKey(Document doc) {
        Object chunkHash = doc.getMetadata().get("chunk_hash");
        if (chunkHash != null && !chunkHash.toString().isBlank()) {
            return chunkHash.toString();
        }
        Object docId = doc.getMetadata().get("document_id");
        Object idx = doc.getMetadata().get("chunk_index");
        Object page = doc.getMetadata().get("page_number");
        if (docId != null && idx != null && page != null) {
            return docId + ":p" + page + ":c" + idx;
        }
        if (docId != null && idx != null) {
            return docId + ":" + idx;
        }
        return doc.getId() != null ? doc.getId() : UUID.randomUUID().toString();
    }
}
