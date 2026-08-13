package com.chatbot;

import com.chatbot.chunking.ChunkService;
import com.chatbot.chunking.SemanticChunker;
import com.chatbot.chunking.TableChunker;
import com.chatbot.extraction.text.CsvExtractor;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.FileUploadSource;
import com.chatbot.service.HashService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DocumentIngestionServiceTest {

    private ChunkService createChunkService() {
        return new ChunkService(List.of(new SemanticChunker(), new TableChunker()));
    }

    @Test
    public void testHashServiceSha256() {
        HashService hashService = new HashService();
        String hash = hashService.sha256("Hello RAG Architecture".getBytes());
        assertNotNull(hash);
        assertEquals(64, hash.length());
    }

    @Test
    public void testChunkService() {
        ChunkService chunkService = createChunkService();
        Document doc = new Document("The Java Chatbot Microservice allows seamless integration of RAG architecture. " +
                "It ingests PDF, CSV, TXT, MD, and image files, extracts content, generates embeddings, " +
                "and stores vector representations inside PostgreSQL with PGVector. " +
                "When a query arrives, top K matching documents are retrieved and passed to Ollama or Gemini.");

        List<Document> chunks = chunkService.chunk(List.of(doc));

        assertNotNull(chunks);
        assertFalse(chunks.isEmpty());
    }

    @Test
    public void testCsvExtractor() {
        CsvExtractor csvExtractor = new CsvExtractor();
        ContentDescriptor csvDescriptor = new ContentDescriptor(ContentDescriptor.Category.CSV, "text/csv", "csv");
        assertTrue(csvExtractor.supports(csvDescriptor));

        String csvContent = "ID,Name,Department,Salary\n101,John Doe,Engineering,95000\n102,Jane Smith,Marketing,88000";
        MockMultipartFile multipartFile = new MockMultipartFile("data.csv", "data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));
        FileUploadSource source = new FileUploadSource(multipartFile);

        List<Document> docs = csvExtractor.extract(source);
        assertNotNull(docs);
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getContent().contains("| John Doe |"));
    }
}
