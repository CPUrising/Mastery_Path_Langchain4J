package com.masterypath.learning.rag;

import com.masterypath.learning.dto.LibraryView;
import com.masterypath.learning.entity.KnowledgeDocument;
import com.masterypath.learning.entity.KnowledgeLibrary;
import com.masterypath.learning.entity.PathLibrary;
import com.masterypath.learning.repository.KnowledgeDocumentRepository;
import com.masterypath.learning.repository.KnowledgeLibraryRepository;
import com.masterypath.learning.repository.PathLibraryRepository;
import com.masterypath.model.ModelSettings;
import com.masterypath.model.ModelSettings.LibraryIndex;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LibraryService {

    private final KnowledgeLibraryRepository libraries;
    private final KnowledgeDocumentRepository documents;
    private final PathLibraryRepository pathLibraries;
    private final MilvusVectorStore vectorStore;
    private final ModelSettings modelSettings;

    @Transactional
    public LibraryView create(String name) {
        KnowledgeLibrary library = libraries.save(KnowledgeLibrary.create(name.strip()));
        return view(library, 0);
    }

    @Transactional(readOnly = true)
    public List<LibraryView> list() {
        return libraries.findAllByOrderByCreatedAtDesc().stream()
                .map(library -> view(library, documents.countByLibraryId(library.getId())))
                .toList();
    }

    @Transactional
    public void delete(String libraryId) {
        KnowledgeLibrary library = libraries.findById(libraryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "library not found: " + libraryId));
        List<KnowledgeDocument> ownDocuments =
                documents.findByLibraryIdOrderByCreatedAtDesc(libraryId);
        LibraryIndex index = modelSettings.indexForRead(libraryId);
        for (KnowledgeDocument document : ownDocuments) {
            try {
                vectorStore.removeByDocumentId(index, document.getId());
            } catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Milvus 删除失败: " + e.getMessage(), e);
            }
        }
        documents.deleteAll(ownDocuments);
        pathLibraries.deleteByLibraryId(libraryId);
        modelSettings.releaseLibraryIndex(libraryId);
        libraries.delete(library);
    }

    @Transactional(readOnly = true)
    public List<String> libraryIdsForPath(String pathId) {
        return pathLibraries.findByPathId(pathId).stream()
                .map(PathLibrary::getLibraryId)
                .toList();
    }

    private static LibraryView view(KnowledgeLibrary library, long documentCount) {
        return new LibraryView(library.getId(), library.getName(), documentCount,
                library.getCreatedAt());
    }
}
