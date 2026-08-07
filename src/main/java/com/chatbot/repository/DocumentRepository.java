package com.chatbot.repository;

import com.chatbot.entity.DocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DocumentRepository extends JpaRepository<DocumentEntity, Long> {

    Optional<DocumentEntity> findByFileHash(String fileHash);

    boolean existsByFileHash(String fileHash);
}
