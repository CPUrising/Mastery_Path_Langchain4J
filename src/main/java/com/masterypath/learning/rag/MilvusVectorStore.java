package com.masterypath.learning.rag;

import com.masterypath.model.ModelSettings.LibraryIndex;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.milvus.MilvusEmbeddingStore;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * Milvus 向量的懒初始化封装。
 *
 * <p>只有真正上传或检索时才连接 Milvus，因此 Milvus 没启动时应用仍可正常启动。
 * 首次连接会按配置的维度自动创建 collection。
 */
@Component
public class MilvusVectorStore {

    private final String host;
    private final int port;
    private final ConcurrentMap<String, EmbeddingStore<TextSegment>> stores = new ConcurrentHashMap<>();

    public MilvusVectorStore(
            @Value("${masterypath.milvus.host}") String host,
            @Value("${masterypath.milvus.port}") int port) {
        this.host = host;
        this.port = port;
    }

    public List<EmbeddingMatch<TextSegment>> search(LibraryIndex index, Embedding query, List<String> libraryIds,
                                                    int maxResults) {
        if (libraryIds == null || libraryIds.isEmpty()) {
            return List.of();
        }
        Filter filter = libraryIds.size() == 1
                ? metadataKey("libraryId").isEqualTo(libraryIds.get(0))
                : metadataKey("libraryId").isIn(libraryIds.toArray(String[]::new));
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(query)
                .maxResults(maxResults)
                .filter(filter)
                .build();
        return embeddingStore(index).search(request).matches();
    }

    public void removeByDocumentId(LibraryIndex index, String documentId) {
        embeddingStore(index).removeAll(metadataKey("documentId").isEqualTo(documentId));
    }

    /** 暴露给 EmbeddingStoreIngestor 使用。 */
    public EmbeddingStore<TextSegment> embeddingStore(LibraryIndex index) {
        return stores.computeIfAbsent(index.collection(), collection -> MilvusEmbeddingStore.builder()
                .host(host)
                .port(port)
                .collectionName(collection)
                .dimension(index.dimension())
                .autoFlushOnInsert(true)
                .build());
    }
}
