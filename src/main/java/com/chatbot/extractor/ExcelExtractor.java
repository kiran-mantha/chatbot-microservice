package com.chatbot.extractor;

import org.apache.poi.ss.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class ExcelExtractor implements DocumentExtractor {

    private static final Logger log = LoggerFactory.getLogger(ExcelExtractor.class);

    @Override
    public boolean supports(String fileExtension) {
        return "xlsx".equalsIgnoreCase(fileExtension) || "xls".equalsIgnoreCase(fileExtension);
    }

    @Override
    public List<Document> extract(MultipartFile file) {
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "spreadsheet.xlsx";
        log.info("ExcelExtractor extracting content from file: {}", filename);
        List<Document> documents = new ArrayList<>();

        try (InputStream is = file.getInputStream(); Workbook workbook = WorkbookFactory.create(is)) {
            DataFormatter dataFormatter = new DataFormatter();
            int totalSheets = workbook.getNumberOfSheets();

            for (int s = 0; s < totalSheets; s++) {
                Sheet sheet = workbook.getSheetAt(s);
                String sheetName = sheet.getSheetName();
                StringBuilder tableBuilder = new StringBuilder();
                tableBuilder.append("### Excel Sheet: ").append(sheetName).append("\n\n");

                int rowIdx = 0;
                int maxCols = 0;

                for (Row row : sheet) {
                    StringBuilder rowBuilder = new StringBuilder("| ");
                    int cellCount = 0;

                    for (Cell cell : row) {
                        String cellVal = dataFormatter.formatCellValue(cell).trim().replaceAll("\n", " ");
                        rowBuilder.append(cellVal).append(" | ");
                        cellCount++;
                    }

                    if (cellCount > 0) {
                        tableBuilder.append(rowBuilder).append("\n");
                        if (rowIdx == 0) {
                            maxCols = cellCount;
                            tableBuilder.append("| ");
                            for (int c = 0; c < maxCols; c++) {
                                tableBuilder.append("--- | ");
                            }
                            tableBuilder.append("\n");
                        }
                        rowIdx++;
                    }
                }

                if (rowIdx > 0) {
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("source", filename);
                    metadata.put("sheet_name", sheetName);
                    metadata.put("content_type", "excel_table");
                    metadata.put("is_table", true);

                    documents.add(new Document(tableBuilder.toString(), metadata));
                }
            }

            log.info("ExcelExtractor created {} Document units from {} sheets in '{}'",
                    documents.size(), totalSheets, filename);
        } catch (Exception e) {
            log.error("Failed to extract content from Excel document '{}': {}", filename, e.getMessage(), e);
            throw new RuntimeException("Excel document extraction failed", e);
        }

        return documents;
    }
}
