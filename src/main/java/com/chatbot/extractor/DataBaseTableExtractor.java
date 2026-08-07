package com.chatbot.extractor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class DataBaseTableExtractor {

    public Document extractTableSchema(String tableName, Map<String, String> columns) {
        StringBuilder sb = new StringBuilder();
        sb.append("### Database Table: ").append(tableName).append("\n\n");
        sb.append("| Column Name | Data Type |\n");
        sb.append("| --- | --- |\n");

        columns.forEach((col, type) -> {
            sb.append("| ").append(col).append(" | ").append(type).append(" |\n");
        });

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("table_name", tableName);
        metadata.put("content_type", "database_table_schema");
        metadata.put("is_table", true);

        return new Document(sb.toString(), metadata);
    }

    public List<Document> extractTableRows(String tableName, List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return List.of();

        StringBuilder sb = new StringBuilder();
        sb.append("### Database Table Rows: ").append(tableName).append("\n\n");

        // Headers
        Map<String, Object> firstRow = rows.get(0);
        sb.append("| ");
        firstRow.keySet().forEach(key -> sb.append(key).append(" | "));
        sb.append("\n| ");
        firstRow.keySet().forEach(key -> sb.append("--- | "));
        sb.append("\n");

        // Rows
        for (Map<String, Object> row : rows) {
            sb.append("| ");
            row.values().forEach(val -> sb.append(val != null ? val.toString() : "").append(" | "));
            sb.append("\n");
        }

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("table_name", tableName);
        metadata.put("content_type", "database_table_data");
        metadata.put("is_table", true);

        return List.of(new Document(sb.toString(), metadata));
    }
}
