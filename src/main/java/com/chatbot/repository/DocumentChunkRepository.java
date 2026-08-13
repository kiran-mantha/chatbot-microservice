package com.chatbot.repository;

import com.chatbot.entity.DocumentChunkEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DocumentChunkRepository extends JpaRepository<DocumentChunkEntity, Long> {

    List<DocumentChunkEntity> findByDocumentId(Long documentId);

    void deleteByDocumentId(Long documentId);

    Optional<DocumentChunkEntity> findByDocumentIdAndChunkIndex(Long documentId, Integer chunkIndex);

    /**
     * BM25-style full-text keyword search using PostgreSQL {@code tsvector}.
     *
     * <p>Uses {@code to_tsvector('english', content)} evaluated inline since the
     * {@code tsv} generated column is added via the DB migration script.
     * Ranks by {@code ts_rank} and returns the top {@code limit} results.
     *
     * <p>When {@code documentId} is non-null, search is scoped to that document only.
     *
     * @param query      user query text (passed to {@code plainto_tsquery})
     * @param limit      maximum number of results
     * @param documentId optional document scope; null = search all documents
     * @return list of matching chunk entities ranked by text relevance
     */
    @Query(value = """
            SELECT dc.*
            FROM document_chunks dc
            WHERE (:documentId IS NULL OR dc.document_id = :documentId)
              AND to_tsvector('english', dc.content) @@ plainto_tsquery('english', :query)
            ORDER BY ts_rank(to_tsvector('english', dc.content), plainto_tsquery('english', :query)) DESC
            LIMIT :limit
            """, nativeQuery = true)
    List<DocumentChunkEntity> findByKeyword(
            @Param("query") String query,
            @Param("limit") int limit,
            @Param("documentId") Long documentId
    );
}
