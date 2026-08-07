package com.chatbot.extractor;

import org.springframework.ai.document.Document;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface DocumentExtractor {

    List<Document> extract(MultipartFile file);

    boolean supports(String fileExtension);
}
