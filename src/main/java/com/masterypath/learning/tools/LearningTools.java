package com.masterypath.learning.tools;

import com.masterypath.learning.dto.AttemptResult;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.service.LearningService;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 导师可调用的学习工具：出题与判分。
 *
 * <p>工具只做确定性的事；模型负责决定什么时候出题、怎么讲解。
 */
@Component("learningTools")
@RequiredArgsConstructor
public class LearningTools {

    private final LearningService learningService;

    @Tool("""
            为当前学习会话创建一道题并保存到题库。返回 question_id。
            出题后只告诉学习者题目已准备好，不要泄露标准答案。
            """)
    public String createQuestion(
            @ToolMemoryId String sessionId,
            @P("题型：choice、short 或 open") String type,
            @P("题干") String prompt,
            @P("选择题选项 JSON，例如 [{\"label\":\"A\",\"body\":\"...\"}]；简答题和开放题传空字符串")
            String optionsJson,
            @P("选择题填正确标签；简答题填参考答案；开放题填写可核查的评分要点") String expectedAnswer,
            @P("解析") String explanation) {
        try {
            Question question = learningService.createQuestion(sessionId, type,
                    prompt, optionsJson, expectedAnswer, explanation);
            return "question_id=" + question.getId()
                    + "; 题目已保存。请只告诉学习者题目已准备好，等待作答。";
        } catch (RuntimeException e) {
            return "出题失败：" + e.getMessage();
        }
    }

    @Tool("""
            为指定题目判分并更新知识点掌握度。
            返回 result（correct / partial / incorrect / ungraded）与解析。
            必须先调用本工具，不要自己编造判分结果。
            """)
    public String gradeAnswer(
            @ToolMemoryId String sessionId,
            @P("题目 id") String questionId,
            @P("学习者答案") String answer) {
        try {
            AttemptResult result = learningService.submitAnswer(sessionId, questionId, answer);
            return "result=" + result.result()
                    + "; correct=" + result.correct()
                    + "; mastery_after=" + result.masteryAfter()
                    + "; explanation=" + result.explanation();
        } catch (RuntimeException e) {
            return "判分失败：" + e.getMessage();
        }
    }
}
