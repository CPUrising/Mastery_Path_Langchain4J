package com.masterypath.learning.rag;

import com.masterypath.learning.dto.DocumentView;
import com.masterypath.learning.entity.KnowledgeDocument;
import com.masterypath.learning.entity.LearningSession;
import com.masterypath.learning.entity.PathLibrary;
import com.masterypath.learning.repository.KnowledgeDocumentRepository;
import com.masterypath.learning.repository.KnowledgeLibraryRepository;
import com.masterypath.learning.repository.LearningSessionRepository;
import com.masterypath.learning.repository.PathLibraryRepository;
import com.masterypath.model.ModelSettings;
import com.masterypath.model.ModelSettings.LibraryIndex;
import com.masterypath.model.RuntimeModels;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class KnowledgeDocumentService {

    private static final DocumentSplitter SPLITTER = DocumentSplitters.recursive(800, 80);
    private static final int RETRIEVAL_TOP_K = 4;
    private static final int MAX_CONTEXT_CHARS = 4000;

    private final LearningSessionRepository sessionRepository;
    private final KnowledgeLibraryRepository libraryRepository;
    private final KnowledgeDocumentRepository documentRepository;
    private final PathLibraryRepository pathLibraries;
    private final DocumentTextExtractor extractor;
    private final ModelSettings modelSettings;
    private final RuntimeModels models;
    private final MilvusVectorStore vectorStore;

    public DocumentView upload(String libraryId, MultipartFile file) {
        requireLibrary(libraryId);
        DocumentTextExtractor.ExtractedDocument extracted = extractor.extract(file);

        KnowledgeDocument document = KnowledgeDocument.create(libraryId, extracted.title(),
                extracted.filename(), extracted.fileType());
        Metadata metadata = Metadata.from(Map.of(
                "libraryId", libraryId,
                "documentId", document.getId(),
                "documentTitle", extracted.title()));
        LibraryIndex index = modelSettings.indexForUpload(libraryId);

        try {
            EmbeddingStoreIngestor.builder()
                    .documentSplitter(SPLITTER)
                    .embeddingModel(models.embedding(index))
                    .embeddingStore(vectorStore.embeddingStore(index))
                    .build()
                    .ingest(Document.from(extracted.text(), metadata));
        } catch (RuntimeException e) {
            log.error("document ingestion failed: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "建立索引失败: " + e.getMessage(), e);
        }

        try {
            documentRepository.save(document);
        } catch (RuntimeException e) {
            vectorStore.removeByDocumentId(index, document.getId());
            throw e;
        }
        return view(document);
    }

    public List<DocumentView> list(String libraryId) {
        requireLibrary(libraryId);
        return documentRepository.findByLibraryIdOrderByCreatedAtDesc(libraryId).stream()
                .map(KnowledgeDocumentService::view)
                .toList();
    }

    public void delete(String documentId) {
        KnowledgeDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "document not found: " + documentId));
        try {
            vectorStore.removeByDocumentId(modelSettings.indexForRead(document.getLibraryId()), documentId);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Milvus 删除失败: " + e.getMessage(), e);
        }
        documentRepository.delete(document);
    }

    /** 给导师回合用的检索上下文；任何一步失败都返回空串，不阻塞对话。 */
    public String contextForSession(String sessionId, String query) {
        LearningSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "session not found: " + sessionId));
        List<String> libraryIds = pathLibraries.findByPathId(session.getPathId()).stream()
                .map(PathLibrary::getLibraryId)
                .toList();
        return context(libraryIds, query);
    }

    public String context(List<String> libraryIds, String query) {
        if (libraryIds == null || libraryIds.isEmpty() || query == null || query.isBlank()) {
            return "";
        }
        Map<LibraryIndex, List<String>> librariesByIndex = new LinkedHashMap<>();
        for (String libraryId : documentRepository.findIndexedLibraryIds(libraryIds)) {
            LibraryIndex index = modelSettings.indexForRead(libraryId);
            librariesByIndex.computeIfAbsent(index, ignored -> new ArrayList<>()).add(libraryId);
        }
        List<List<EmbeddingMatch<TextSegment>>> results = new ArrayList<>();
        for (var entry : librariesByIndex.entrySet()) {
            LibraryIndex index = entry.getKey();
            try {
                Embedding vector = models.embedding(index).embed(query).content();
                results.add(vectorStore.search(index, vector, entry.getValue(), RETRIEVAL_TOP_K));
            } catch (RuntimeException e) {
                log.warn("资料检索失败，向量集合 {}", index.collection(), e);
            }
        }

        StringBuilder context = new StringBuilder();
        int citation = 0;
        // 不同模型的分数不可直接比较，按各集合内部的名次轮流取资料。
        for (int rank = 0; rank < RETRIEVAL_TOP_K && citation < RETRIEVAL_TOP_K; rank++) {
            for (List<EmbeddingMatch<TextSegment>> matches : results) {
                if (rank >= matches.size()) {
                    continue;
                }
                TextSegment segment = matches.get(rank).embedded();
                String title = segment.metadata().getString("documentTitle");
                context.append("[资料").append(++citation).append("]");
                if (title != null && !title.isBlank()) {
                    context.append(" 《").append(title).append("》");
                }
                context.append("\n").append(segment.text()).append("\n\n");
                if (citation == RETRIEVAL_TOP_K || context.length() >= MAX_CONTEXT_CHARS) {
                    return context.toString().strip();
                }
            }
        }
        return context.toString().strip();
    }

    private void requireLibrary(String libraryId) {
        if (!libraryRepository.existsById(libraryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "library not found: " + libraryId);
        }
    }

    private static DocumentView view(KnowledgeDocument document) {
        return new DocumentView(document.getId(), document.getTitle(),
                document.getFilename(), document.getFileType(), document.getCreatedAt());
    }
}
