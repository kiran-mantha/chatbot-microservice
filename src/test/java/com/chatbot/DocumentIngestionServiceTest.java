package com.chatbot;

import com.chatbot.extractor.CsvExtractor;
import com.chatbot.extractor.WordExtractor;
import com.chatbot.extractor.ExcelExtractor;
import com.chatbot.service.ChunkService;
import com.chatbot.service.HashService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DocumentIngestionServiceTest {

    @Test
    public void testHashServiceSha256() {
        HashService hashService = new HashService();
        String hash = hashService.sha256("Hello RAG Architecture".getBytes());
        assertNotNull(hash);
        assertEquals(64, hash.length());
    }

    @Test
    public void testChunkService() {
        ChunkService chunkService = new ChunkService();
        Document doc = new Document("The Java Chatbot Microservice allows seamless integration of RAG architecture. " +
                "It ingests PDF, DOCX, XLSX, CSV, and TXT files, extracts content, generates embeddings, " +
                "and stores vector representations inside PostgreSQL with PGVector. " +
                "When a query arrives, top K matching documents are retrieved and passed to Ollama or Gemini.");

        List<Document> chunks = chunkService.chunk(List.of(doc));

        assertNotNull(chunks);
        assertFalse(chunks.isEmpty());
    }

    @Test
    public void testCsvExtractor() {
        CsvExtractor csvExtractor = new CsvExtractor();
        assertTrue(csvExtractor.supports("csv"));

        String csvContent = "ID,Name,Department,Salary\n101,John Doe,Engineering,95000\n102,Jane Smith,Marketing,88000";
        MockMultipartFile file = new MockMultipartFile("data.csv", "data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        List<Document> docs = csvExtractor.extract(file);
        assertNotNull(docs);
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getContent().contains("| John Doe |"));
    }

    @Test
    public void testWordExtractorSupport() {
        WordExtractor wordExtractor = new WordExtractor();
        assertTrue(wordExtractor.supports("docx"));
        assertTrue(wordExtractor.supports("doc"));
        assertFalse(wordExtractor.supports("pdf"));
    }

    @Test
    public void testExcelExtractorSupport() {
        ExcelExtractor excelExtractor = new ExcelExtractor();
        assertTrue(excelExtractor.supports("xlsx"));
        assertTrue(excelExtractor.supports("xls"));
        assertFalse(excelExtractor.supports("txt"));
    }
}
