package com.chatbot.service;

import com.chatbot.chunking.ChunkService;
import com.chatbot.chunking.SemanticChunker;
import com.chatbot.chunking.TableChunker;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ChunkService}, focusing on row-aware chunking of markdown
 * tables (content_type=table) vs semantic chunking of plain text.
 */
class ChunkServiceTest {

    private ChunkService createChunkService() {
        return new ChunkService(List.of(new SemanticChunker(), new TableChunker()));
    }

    private static Document tableDoc(String content) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("content_type", "table");
        meta.put("source", "test.pdf");
        meta.put("page_number", 1);
        return new Document(content, meta);
    }

    @Test
    void smallTableStaysSingleChunk() {
        ChunkService chunkService = createChunkService();
        String table = "| Trade | Count |\n| --- | --- |\n| Civil Worker | 120 |\n| Mason | 40 |";
        List<Document> chunks = chunkService.chunk(List.of(tableDoc(table)));

        assertEquals(1, chunks.size(), "small table should fit in one chunk");
        Document c = chunks.get(0);
        assertTrue(c.getContent().contains("| Trade | Count |"));
        assertTrue(c.getContent().contains("| --- | --- |"));
        assertEquals("table", c.getMetadata().get("content_type"));
        assertEquals(0, c.getMetadata().get("chunk_index"));
    }

    @Test
    void largeTablePreservesHeaderInEveryChunk() {
        ChunkService chunkService = createChunkService();
        // 120 data rows to test multi-chunk table splitting under token ceiling
        StringBuilder sb = new StringBuilder("| Trade | Count |\n| --- | --- |\n");
        for (int i = 1; i <= 120; i++) {
            sb.append("| Worker ").append(i).append(" | ").append(i * 5).append(" |\n");
        }
        String table = sb.toString();
        List<Document> chunks = chunkService.chunk(List.of(tableDoc(table)));

        assertTrue(chunks.size() >= 2, "expected >1 chunk, got " + chunks.size());

        for (int i = 0; i < chunks.size(); i++) {
            Document c = chunks.get(i);
            String content = c.getContent();
            assertTrue(content.contains("| Trade | Count |"), "chunk " + i + " missing header row");
            assertTrue(content.contains("| --- | --- |"), "chunk " + i + " missing separator row");
            assertEquals("table", c.getMetadata().get("content_type"), "chunk " + i);
            assertEquals(i, c.getMetadata().get("chunk_index"), "chunk_index mismatch on chunk " + i);
        }
    }

    @Test
    void nonTableTextStillSplitSemantically() {
        ChunkService chunkService = createChunkService();
        String longText = "# Section 1\n" + "The Java Chatbot Microservice supports RAG ingestion. ".repeat(40)
                + "\n\n# Section 2\n" + "It features hybrid retrieval with PGVector and BM25. ".repeat(40);
        Map<String, Object> meta = new HashMap<>();
        meta.put("content_type", "text");
        Document doc = new Document(longText, meta);

        List<Document> chunks = chunkService.chunk(List.of(doc));

        assertTrue(chunks.size() >= 2, "heading-separated long text should be split into multiple chunks");
        assertEquals("text", chunks.get(0).getMetadata().get("content_type"));
    }

    @Test
    void veryLargeRowEmittedWithoutInfiniteLoop() {
        ChunkService chunkService = createChunkService();
        String header = "| Header |\n| --- |";
        String hugeRow = "| " + "x".repeat(2000) + " |";
        String table = header + "\n" + hugeRow + "\n";

        List<Document> chunks = chunkService.chunk(List.of(tableDoc(table)));

        assertFalse(chunks.isEmpty(), "must emit at least one chunk for a giant row");
        String last = chunks.get(chunks.size() - 1).getContent();
        assertTrue(last.contains("x".repeat(100)), "giant row content should be present");
    }

    @Test
    void multiPageDocumentAssignsSequentialChunkIndices() {
        ChunkService chunkService = createChunkService();
        Document page1 = new Document("Page 1 content about project overview", Map.of("content_type", "text", "page_number", 1));
        Document page2 = new Document("Page 2 content with workforce details: 10 plumbers active", Map.of("content_type", "text", "page_number", 2));
        Document page3 = new Document("Page 3 content with incident details", Map.of("content_type", "text", "page_number", 3));

        List<Document> chunks = chunkService.chunk(List.of(page1, page2, page3));

        assertEquals(3, chunks.size());
        assertEquals(0, chunks.get(0).getMetadata().get("chunk_index"));
        assertEquals(1, chunks.get(1).getMetadata().get("chunk_index"));
        assertEquals(2, chunks.get(2).getMetadata().get("chunk_index"));
        assertEquals(1, chunks.get(0).getMetadata().get("next_chunk_index"));
        assertEquals(0, chunks.get(1).getMetadata().get("prev_chunk_index"));
        assertEquals(2, chunks.get(1).getMetadata().get("next_chunk_index"));
        assertEquals(1, chunks.get(2).getMetadata().get("prev_chunk_index"));
    }
}