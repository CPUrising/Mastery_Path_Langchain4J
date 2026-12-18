package com.masterypath.coach.tools;
import com.masterypath.coach.CoachText;

import com.masterypath.coach.domain.CoachRun;
import com.masterypath.learning.rag.KnowledgeDocumentService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 教练的资料检索工具。
 *
 * <p>直接复用现有 RAG：按教练 session 所属路径关联的资料库做检索。
 * 检索失败或没有资料时返回可读提示，不阻塞教练循环。
 */
@Component
@RequiredArgsConstructor
public class CoachMaterialSearch {

    private final KnowledgeDocumentService documentService;

    public String search(CoachRun run, String query) {
        String normalizedQuery = query == null ? "" : query.strip();
        if (normalizedQuery.isBlank()) {
            return "未提供检索关键词。";
        }
        String context;
        try {
            context = documentService.contextForSession(run.getSessionId(), normalizedQuery);
        } catch (RuntimeException e) {
            return "查询：" + normalizedQuery + "\n资料检索失败：" + e.getMessage();
        }
        if (context == null || context.isBlank()) {
            return "查询：" + normalizedQuery + "\n未找到相关资料。";
        }
        return "查询：" + normalizedQuery + "\n" + context;
    }
}
