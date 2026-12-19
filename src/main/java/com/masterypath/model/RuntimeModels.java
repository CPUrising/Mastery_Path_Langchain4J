package com.masterypath.model;

import com.masterypath.model.ModelSettings.LibraryIndex;
import com.masterypath.model.OpenAiModelProvider.Target;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class RuntimeModels {

    private record ChatClients(Target target, ChatModel chat, StreamingChatModel streaming) {
    }

    private record EmbeddingClient(Target target, EmbeddingModel model) {
    }

    private record EmbeddingKey(String providerId, String model) {
    }

    private final ModelSettings settings;
    private final OpenAiModelProvider openAi;
    private final ConcurrentMap<EmbeddingKey, EmbeddingClient> embeddings = new ConcurrentHashMap<>();
    private volatile ChatClients chatClients;

    RuntimeModels(ModelSettings settings, OpenAiModelProvider openAi) {
        this.settings = settings;
        this.openAi = openAi;
    }

    public ChatModel chat() {
        return chatClients().chat();
    }

    public StreamingChatModel streaming() {
        return chatClients().streaming();
    }

    public EmbeddingModel embedding(LibraryIndex index) {
        Target target = settings.embeddingTarget(index);
        EmbeddingKey key = new EmbeddingKey(index.providerId(), index.model());
        return embeddings.compute(key, (ignored, existing) -> {
            if (existing != null && existing.target().equals(target)) {
                return existing;
            }
            return new EmbeddingClient(target, openAi.embedding(target).build());
        }).model();
    }

    private ChatClients chatClients() {
        Target target = settings.chatTarget();
        ChatClients current = chatClients;
        if (current != null && current.target().equals(target)) {
            return current;
        }
        synchronized (this) {
            current = chatClients;
            if (current == null || !current.target().equals(target)) {
                current = new ChatClients(target, openAi.chat(target).build(),
                        openAi.streaming(target).build());
                chatClients = current;
            }
            return current;
        }
    }
}
