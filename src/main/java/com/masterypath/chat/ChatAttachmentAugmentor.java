package com.masterypath.chat;

import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.rag.AugmentationRequest;
import dev.langchain4j.rag.AugmentationResult;
import dev.langchain4j.rag.RetrievalAugmentor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 把附件添加到当前模型请求，历史记忆仍保留原始文字。 */
@Component
public class ChatAttachmentAugmentor implements RetrievalAugmentor {
    static final String ATTACHMENTS = "chatAttachments";

    @Override
    public AugmentationResult augment(AugmentationRequest request) {
        List<Content> attachments = request.metadata().invocationParameters().getOrDefault(ATTACHMENTS, List.of());
        var original = (UserMessage) request.chatMessage();
        if (attachments.isEmpty()) return new AugmentationResult(original, List.of());

        List<Content> content = new ArrayList<>(original.contents());
        content.addAll(attachments);
        return new AugmentationResult(original.toBuilder().contents(content).build(), List.of());
    }
}
