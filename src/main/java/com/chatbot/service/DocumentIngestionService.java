package com.chatbot.service;

import com.chatbot.dto.DocumentChunk;
import com.chatbot.dto.DocumentUploadResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class DocumentIngestionService {

    private final EmbeddingService embeddingService;
    private final VectorSearchService vectorSearchService;

    @Value("${chatbot.rag.chunk-size:500}")
    private int chunkSize;

    @Value("${chatbot.rag.chunk-overlap:50}")
    private int chunkOverlap;

    public DocumentIngestionService(EmbeddingService embeddingService, VectorSearchService vectorSearchService) {
        this.embeddingService = embeddingService;
        this.vectorSearchService = vectorSearchService;
    }

    public DocumentUploadResponse processAndIngestDocument(MultipartFile file) {
        String fileName = file.getOriginalFilename();
        if (fileName == null) fileName = "uploaded_file";
        
        String fileExtension = getFileExtension(fileName).toLowerCase();
        log.info("Processing uploaded document '{}' (Type: {}, Size: {} bytes)", fileName, fileExtension, file.getSize());

        try {
            String extractedText;
            switch (fileExtension) {
                case "pdf":
                    extractedText = parsePdf(file.getInputStream());
                    break;
                case "docx":
                    extractedText = parseDocx(file.getInputStream());
                    break;
                case "txt":
                case "md":
                    extractedText = new String(file.getBytes(), StandardCharsets.UTF_8);
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported file type: " + fileExtension + 
                            ". Supported formats are .pdf, .docx, .txt, .md");
            }

            if (extractedText == null || extractedText.trim().isEmpty()) {
                throw new IllegalArgumentException("File content is empty or could not be parsed.");
            }

            List<String> chunks = splitTextIntoChunks(extractedText, chunkSize, chunkOverlap);
            log.info("Extracted {} text chunks from file '{}'. Generating embeddings and storing in Elasticsearch...", 
                    chunks.size(), fileName);

            int indexedCount = 0;
            for (int i = 0; i < chunks.size(); i++) {
                String chunkContent = chunks.get(i);
                List<Float> embedding = embeddingService.generateEmbedding(chunkContent);

                DocumentChunk documentChunk = DocumentChunk.builder()
                        .id(UUID.randomUUID().toString())
                        .fileName(fileName)
                        .fileType(fileExtension)
                        .chunkIndex(i)
                        .content(chunkContent)
                        .vector(embedding)
                        .build();

                vectorSearchService.indexDocumentChunk(documentChunk);
                indexedCount++;
            }

            return DocumentUploadResponse.builder()
                    .fileName(fileName)
                    .fileType(fileExtension)
                    .fileSize(file.getSize())
                    .totalChunksCreated(indexedCount)
                    .status("SUCCESS")
                    .message("Document successfully processed and indexed into vector database.")
                    .build();

        } catch (Exception e) {
            log.error("Failed to ingest document '{}': {}", fileName, e.getMessage(), e);
            return DocumentUploadResponse.builder()
                    .fileName(fileName)
                    .fileType(fileExtension)
                    .fileSize(file.getSize())
                    .totalChunksCreated(0)
                    .status("FAILED")
                    .message("Ingestion error: " + e.getMessage())
                    .build();
        }
    }

    private String parsePdf(InputStream inputStream) throws Exception {
        byte[] bytes = inputStream.readAllBytes();
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            return stripper.getText(document);
        }
    }

    private String parseDocx(InputStream inputStream) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(inputStream)) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                sb.append(p.getText()).append("\n");
            }
            return sb.toString();
        }
    }

    public List<String> splitTextIntoChunks(String text, int targetChunkSize, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) return chunks;

        int textLength = text.length();
        int start = 0;

        while (start < textLength) {
            int end = Math.min(start + targetChunkSize, textLength);
            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end == textLength) break;
            start += (targetChunkSize - overlap);
        }
        return chunks;
    }

    private String getFileExtension(String filename) {
        int lastDotIndex = filename.lastIndexOf('.');
        if (lastDotIndex == -1) return "";
        return filename.substring(lastDotIndex + 1);
    }
}
