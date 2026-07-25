package com.chatbot.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.DenseVectorProperty;
import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch._types.query_dsl.MatchAllQuery;
import co.elastic.clients.elasticsearch.core.IndexResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.ExistsRequest;
import com.chatbot.dto.ChatResponse;
import com.chatbot.dto.DocumentChunk;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class VectorSearchService {

    private final ElasticsearchClient esClient;

    @Value("${elasticsearch.index-name:chatbot-knowledge-base}")
    private String indexName;

    @Value("${elasticsearch.vector-dimension:768}")
    private int vectorDimension;

    public VectorSearchService(ElasticsearchClient esClient) {
        this.esClient = esClient;
    }

    @PostConstruct
    public void ensureIndexExists() {
        try {
            boolean exists = esClient.indices().exists(ExistsRequest.of(e -> e.index(indexName))).value();
            if (!exists) {
                log.info("Creating Elasticsearch index '{}' with vector dimension {}...", indexName, vectorDimension);

                Map<String, Property> properties = new HashMap<>();
                properties.put("fileName", Property.of(p -> p.keyword(k -> k)));
                properties.put("fileType", Property.of(p -> p.keyword(k -> k)));
                properties.put("chunkIndex", Property.of(p -> p.integer(i -> i)));
                properties.put("content", Property.of(p -> p.text(t -> t)));
                properties.put("vector", Property.of(p -> p.denseVector(DenseVectorProperty.of(d -> 
                        d.dims(vectorDimension)
                         .index(true)
                         .similarity("cosine")
                ))));

                CreateIndexRequest createIndexRequest = CreateIndexRequest.of(c -> c
                        .index(indexName)
                        .mappings(m -> m.properties(properties))
                );

                esClient.indices().create(createIndexRequest);
                log.info("Successfully created Elasticsearch index '{}'.", indexName);
            } else {
                log.info("Elasticsearch index '{}' already exists.", indexName);
            }
        } catch (Exception e) {
            log.error("Error ensuring Elasticsearch index existence: {}", e.getMessage(), e);
        }
    }

    public void indexDocumentChunk(DocumentChunk chunk) throws IOException {
        IndexResponse response = esClient.index(i -> i
                .index(indexName)
                .id(chunk.getId())
                .document(chunk)
        );
        log.debug("Indexed document chunk '{}' with result: {}", chunk.getId(), response.result());
    }

    public List<ChatResponse.SourceDocument> searchSimilarChunks(List<Float> queryVector, int topK) {
        List<ChatResponse.SourceDocument> results = new ArrayList<>();
        try {
            SearchResponse<DocumentChunk> searchResponse = esClient.search(s -> s
                    .index(indexName)
                    .knn(k -> k
                            .field("vector")
                            .queryVector(queryVector)
                            .k((long) topK)
                            .numCandidates(100L)
                    ),
                    DocumentChunk.class
            );

            for (Hit<DocumentChunk> hit : searchResponse.hits().hits()) {
                DocumentChunk chunk = hit.source();
                if (chunk != null) {
                    results.add(ChatResponse.SourceDocument.builder()
                            .fileName(chunk.getFileName())
                            .content(chunk.getContent())
                            .score(hit.score())
                            .build());
                }
            }
            log.info("Retrieved {} similar document chunks from Elasticsearch.", results.size());
        } catch (Exception e) {
            log.error("Failed to perform vector search on Elasticsearch index '{}': {}", indexName, e.getMessage(), e);
        }
        return results;
    }
}
