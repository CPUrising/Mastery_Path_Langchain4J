package com.masterypath.model;

import com.masterypath.learning.repository.KnowledgeDocumentRepository;
import com.masterypath.model.ModelSettingsStore.Provider;
import com.masterypath.model.ModelSettingsStore.Selection;
import com.masterypath.model.OpenAiModelProvider.Target;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class ModelSettings {

    public enum Kind { CHAT, EMBEDDING }

    public record ProviderInput(@Size(max = 36) String id,
                                @NotBlank @Size(max = 100) String name,
                                @NotBlank @Size(max = 512) String baseUrl,
                                @Size(max = 4096) String apiKey) {
    }

    public record ConnectionInput(@Size(max = 36) String providerId,
                                  @NotBlank @Size(max = 512) String baseUrl,
                                  @Size(max = 4096) String apiKey) {
    }

    public record ModelInput(@NotNull Kind kind,
                             @NotBlank @Size(max = 36) String providerId,
                             @NotBlank @Size(max = 250) String model) {
    }

    public record ProviderView(String id, String name, String baseUrl, boolean hasApiKey) {
    }

    public record ModelView(String providerId, String model, Integer dimension) {
    }

    public record SettingsView(List<ProviderView> providers, ModelView chat, ModelView embedding) {
    }

    public record TestResult(Integer dimension) {
    }

    public record LibraryIndex(String providerId, String model, int dimension, String collection) {
    }

    private final ModelSettingsStore store;
    private final OpenAiModelProvider openAi;
    private final KnowledgeDocumentRepository documents;
    private final Target legacyChat;
    private final Selection legacyEmbedding;

    ModelSettings(ModelSettingsStore store, OpenAiModelProvider openAi,
                  KnowledgeDocumentRepository documents,
                  @Value("${langchain4j.open-ai.streaming-chat-model.base-url:${OPENAI_BASE_URL:https://api.openai.com/v1}}") String baseUrl,
                  @Value("${langchain4j.open-ai.streaming-chat-model.api-key:${OPENAI_API_KEY:}}") String apiKey,
                  @Value("${langchain4j.open-ai.streaming-chat-model.model-name:${OPENAI_MODEL:gpt-4.1-mini}}") String chatModel,
                  @Value("${masterypath.embedding.model-name:${EMBEDDING_MODEL:Qwen3-Embedding}}") String embeddingModel,
                  @Value("${masterypath.embedding.dimension:${EMBEDDING_DIMENSION:2560}}") int dimension,
                  @Value("${masterypath.milvus.collection}") String collection) {
        this.store = store;
        this.openAi = openAi;
        this.documents = documents;
        this.legacyChat = new Target(baseUrl, apiKey, chatModel, true);
        this.legacyEmbedding = new Selection(null, embeddingModel, dimension, collection);
    }

    public SettingsView view() {
        ModelView chat = store.selection(Kind.CHAT).map(ModelSettings::view)
                .orElseGet(() -> hasLegacyProvider() ? new ModelView(null, legacyChat.model(), null) : null);
        ModelView embedding = store.selection(Kind.EMBEDDING).map(ModelSettings::view)
                .orElseGet(() -> hasLegacyProvider() ? view(legacyEmbedding) : null);
        return new SettingsView(store.providers().stream().map(ModelSettings::view).toList(),
                chat, embedding);
    }

    public synchronized ProviderView saveProvider(ProviderInput input) {
        String baseUrl = normalizeUrl(input.baseUrl());
        Provider previous = input.id() == null ? null : requireProvider(input.id());
        if (previous != null && !previous.baseUrl().equals(baseUrl) && store.providerInUse(previous.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "当前服务商正被默认模型或资料库使用。请为新地址添加一个服务商。");
        }
        String id = previous == null ? UUID.randomUUID().toString() : previous.id();
        Provider provider = new Provider(id, input.name().strip(), baseUrl,
                resolveKey(previous, baseUrl, input.apiKey()));
        if (previous != null && !previous.apiKey().equals(provider.apiKey())) {
            for (var usage : store.usedModels(id)) {
                openAi.test(usage.kind(), target(provider, usage.model()));
            }
        }
        store.saveProvider(provider);
        return view(provider);
    }

    public List<String> discover(ConnectionInput input) {
        String baseUrl = normalizeUrl(input.baseUrl());
        Provider saved = input.providerId() == null ? null : requireProvider(input.providerId());
        return openAi.discover(baseUrl, resolveKey(saved, baseUrl, input.apiKey()));
    }

    public TestResult test(ModelInput input) {
        Provider provider = requireProvider(input.providerId());
        return new TestResult(openAi.test(input.kind(), target(provider, input.model().strip())));
    }

    public ModelView apply(ModelInput input) {
        Provider verified = requireProvider(input.providerId());
        String model = input.model().strip();
        Integer dimension = openAi.test(input.kind(), target(verified, model));
        synchronized (this) {
            if (!verified.equals(requireProvider(verified.id()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "测试时服务商配置发生变化，请重新应用。");
            }
            String collection = null;
            boolean adoptLegacy = false;
            if (input.kind() == Kind.EMBEDDING) {
                adoptLegacy = model.equals(legacyEmbedding.model())
                        && Objects.equals(dimension, legacyEmbedding.dimension())
                        && verified.baseUrl().equals(legacyChat.baseUrl().replaceFirst("/+$", ""));
                collection = store.selection(Kind.EMBEDDING)
                        .filter(old -> old.providerId().equals(verified.id()) && old.model().equals(model)
                                && Objects.equals(old.dimension(), dimension))
                        .map(Selection::collection)
                        .orElseGet(() -> "masterypath_index_" + UUID.randomUUID().toString().replace("-", ""));
                if (adoptLegacy) {
                    collection = legacyEmbedding.collection();
                }
            }
            Selection selected = new Selection(verified.id(), model, dimension, collection);
            store.select(input.kind(), selected, adoptLegacy);
            return view(selected);
        }
    }

    Target chatTarget() {
        return store.selection(Kind.CHAT)
                .map(selection -> target(requireProvider(selection.providerId()), selection.model()))
                .orElseGet(() -> {
                    if (!hasLegacyProvider()) {
                        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                                "请先在「模型设置」中应用一个对话模型。");
                    }
                    return legacyChat;
                });
    }

    Target embeddingTarget(LibraryIndex index) {
        if (index.providerId() == null) {
            if (!hasLegacyProvider()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "请配置此资料库原先使用的 Embedding 服务商。");
            }
            return new Target(legacyChat.baseUrl(), legacyChat.apiKey(), index.model(), true);
        }
        return target(requireProvider(index.providerId()), index.model());
    }

    /** 资料库首次索引时固定模型，之后检索与追加文档都使用同一份配置。 */
    public synchronized LibraryIndex indexForUpload(String libraryId) {
        return index(store.libraryIndex(libraryId).orElseGet(() -> {
            Selection selection = legacyEmbedding;
            if (documents.countByLibraryId(libraryId) == 0) {
                selection = store.selection(Kind.EMBEDDING).orElseGet(() -> {
                    if (!hasLegacyProvider()) {
                        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                                "请先在「模型设置」中应用一个 Embedding 模型。");
                    }
                    return legacyEmbedding;
                });
            }
            LibraryIndex index = index(selection);
            embeddingTarget(index);
            return store.bindLibrary(libraryId, selection);
        }));
    }

    public LibraryIndex indexForRead(String libraryId) {
        return index(store.libraryIndex(libraryId).orElse(legacyEmbedding));
    }

    public void releaseLibraryIndex(String libraryId) {
        store.unbindLibrary(libraryId);
    }

    private boolean hasLegacyProvider() {
        return !legacyChat.apiKey().isBlank()
                || !legacyChat.baseUrl().replaceFirst("/+$", "").equals("https://api.openai.com/v1");
    }

    private Provider requireProvider(String id) {
        return store.provider(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到所选服务商。"));
    }

    private static String resolveKey(Provider saved, String baseUrl, String supplied) {
        if (supplied == null && saved != null && saved.baseUrl().equals(baseUrl)) {
            return saved.apiKey();
        }
        String key = supplied == null ? "" : supplied.strip();
        if (key.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "API Key 包含无效字符。");
        }
        return key;
    }

    private static String normalizeUrl(String input) {
        try {
            URI uri = URI.create(input.strip());
            if (("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getQuery() == null && uri.getFragment() == null
                    && uri.getPort() <= 65535) {
                return uri.toASCIIString().replaceFirst("/+$", "");
            }
        } catch (IllegalArgumentException ignored) {
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "请输入 HTTP 或 HTTPS 的 Base URL，例如 https://api.openai.com/v1。");
    }

    private static Target target(Provider provider, String model) {
        return new Target(provider.baseUrl(), provider.apiKey(), model, false);
    }

    private static LibraryIndex index(Selection selection) {
        return new LibraryIndex(selection.providerId(), selection.model(),
                selection.dimension(), selection.collection());
    }

    private static ModelView view(Selection selection) {
        return new ModelView(selection.providerId(), selection.model(), selection.dimension());
    }

    private static ProviderView view(Provider provider) {
        return new ProviderView(provider.id(), provider.name(), provider.baseUrl(),
                !provider.apiKey().isEmpty());
    }
}
