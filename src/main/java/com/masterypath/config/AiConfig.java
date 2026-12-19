package com.masterypath.config;

import com.masterypath.chat.ChatAttachmentAugmentor;
import com.masterypath.chat.CoachAssistant;
import com.masterypath.chat.CoachToolProvider;
import com.masterypath.model.RuntimeModels;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatModelStreamingEvent;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;

import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Flow;

@Configuration
public class AiConfig {

    /**
     * 每个 sessionId 一个记忆窗口；持久化交给 {@link ChatMemoryStore}。
     */
    @Bean
    ChatMemoryProvider chatMemoryProvider(ChatMemoryStore chatMemoryStore) {
        return memoryId -> MessageWindowChatMemory.builder()
                .id(memoryId)
                .maxMessages(40)
                .chatMemoryStore(chatMemoryStore)
                .build();
    }

    @Bean
    CoachAssistant coachAssistant(@Qualifier("openAiStreamingChatModel") StreamingChatModel streaming,
                                  ChatMemoryProvider memory, CoachToolProvider tools,
                                  ChatAttachmentAugmentor attachments) {
        return AiServices.builder(CoachAssistant.class)
                .streamingChatModel(streaming)
                .chatMemoryProvider(memory)
                .toolProvider(tools)
                .retrievalAugmentor(attachments)
                .storeRetrievedContentInChatMemory(false)
                .build();
    }

    @Bean
    ChatModel outlineChatModel(RuntimeModels models) {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return models.chat().chat(request);
            }
        };
    }

    @Bean
    StreamingChatModel openAiStreamingChatModel(RuntimeModels models) {
        return new StreamingChatModel() {
            @Override
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                models.streaming().chat(request, handler);
            }

            @Override
            public Flow.Publisher<ChatModelStreamingEvent> doChat(ChatRequest request) {
                return models.streaming().chat(request);
            }
        };
    }
}
