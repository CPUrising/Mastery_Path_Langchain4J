package com.masterypath.learning.repository;

import com.masterypath.learning.entity.KnowledgeDocument;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, String> {

    List<KnowledgeDocument> findByLibraryIdOrderByCreatedAtDesc(String libraryId);

    long countByLibraryId(String libraryId);

    @Query("select distinct document.libraryId from KnowledgeDocument document where document.libraryId in :libraryIds")
    List<String> findIndexedLibraryIds(Collection<String> libraryIds);

    void deleteByLibraryId(String libraryId);
}
