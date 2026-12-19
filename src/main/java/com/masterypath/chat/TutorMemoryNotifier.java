package com.masterypath.chat;

import com.masterypath.learning.dto.AttemptResult;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.repository.QuestionRepository;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

/**
 * 把答题卡的作答事件补进导师的对话记忆。
 *
 * <p>答题卡组件直接调用判分接口；把结果补进旧版导师的会话记忆，方便后续答疑。
 * 由导师调用 {@code gradeAnswer} 的路径
 * 不经过这里，避免重复写入。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TutorMemoryNotifier {

    private final ChatMemoryProvider chatMemoryProvider;
    private final QuestionRepository questionRepository;

    public void recordCardAttempt(String sessionId, String questionId,
                                  String answer, AttemptResult result) {
        if ("ungraded".equals(result.result())) {
            return;
        }
        Question question = questionRepository.findById(questionId).orElse(null);
        if (question == null) {
            return;
        }
        String message = """
                [答题卡] 学习者已在答题卡组件中提交作答，系统已完成判分。
                题目 ID：%s
                题目：%s
                学习者答案：%s
                判分结果：%s（%s）
                解析：%s
                当前知识点掌握度：%d%%
                请基于这次作答继续讲解或安排下一步；不要重复判分，也不要再出同一道题。
                """.formatted(question.getId(), question.getPrompt(), answer,
                resultLabel(result.result()), result.result(),
                explanation(result.explanation()),
                Math.round(result.masteryAfter() * 100));
        try {
            ChatMemory memory = chatMemoryProvider.get(sessionId);
            memory.add(UserMessage.from(message));
        } catch (RuntimeException e) {
            // 记忆写入失败不应影响判分结果，降级为只记录日志。
            log.warn("Failed to append card attempt to tutor memory for session {}",
                    sessionId, e);
        }
    }

    private static String resultLabel(String result) {
        return switch (result) {
            case "correct" -> "正确";
            case "partial" -> "部分正确";
            case "incorrect" -> "错误";
            default -> result;
        };
    }

    private static String explanation(String explanation) {
        return explanation == null || explanation.isBlank() ? "（无解析）" : explanation;
    }
}
