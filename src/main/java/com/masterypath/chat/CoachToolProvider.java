package com.masterypath.chat;

import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.service.CoachService;
import dev.langchain4j.agent.tool.ReturnBehavior;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** 只向模型暴露换题意图。题目 ID 和换题原话由本次请求绑定，模型无需填写参数。 */
@Component
@RequiredArgsConstructor
public class CoachToolProvider implements ToolProvider {
    static final String CONVERSATION = "conversation";
    static final String RESULT = "replacement";
    record Result(String reply, CoachRunView run) {}

    private static final ToolSpecification REPLACE = ToolSpecification.builder()
            .name("replaceQuestion")
            .description("学习者本次明确要求更换当前未答题目时调用。仅提问、质疑或要求提示时不要调用。")
            .parameters(JsonObjectSchema.builder().build())
            .build();

    private final CoachService coachService;

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        InvocationParameters parameters = request.invocationParameters();
        CoachService.Conversation turn = parameters.get(CONVERSATION);
        var tools = ToolProviderResult.builder();
        if (turn.replaceableQuestionId() != null && !parameters.containsKey(ChatAttachmentAugmentor.ATTACHMENTS)) {
            tools.add(REPLACE, (call, memoryId) -> replace(parameters, turn, request.userMessage().singleText()),
                    ReturnBehavior.IMMEDIATE);
        }
        return tools.build();
    }

    private String replace(InvocationParameters parameters, CoachService.Conversation turn, String feedback) {
        // 即使模型在同一轮发出多次工具调用，也只执行一次。
        synchronized (parameters) {
            Result result = parameters.get(RESULT);
            if (result != null) return result.reply();
            try {
                result = new Result(CoachService.REPLACEMENT_REPLY, coachService.replaceQuestion(turn, feedback));
            } catch (ResponseStatusException e) {
                result = new Result(e.getReason(), null);
            }
            parameters.put(RESULT, result);
            return result.reply();
        }
    }
}
