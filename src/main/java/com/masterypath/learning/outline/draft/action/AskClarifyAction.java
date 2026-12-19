package com.masterypath.learning.outline.draft.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.agent.AgentAction;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStepType;
import com.masterypath.learning.outline.draft.service.OutlineDraftRunStore;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/** 抛出澄清问题卡，等待用户回答后继续。 */
@Component
@RequiredArgsConstructor
public class AskClarifyAction implements AgentAction<OutlineDraftRun, OutlineDraftDecision> {

    private final OutlineDraftRunStore runStore;
    private final ObjectMapper objectMapper;

    @Override public String type() { return "ASK_CLARIFY"; }
    @Override public boolean blocksForInput() { return true; }

    @Override
    public void execute(OutlineDraftRun run, OutlineDraftDecision decision) {
        List<ClarifyQuestion> questions = decision.questions();
        String json;
        try {
            json = objectMapper.writeValueAsString(questions);
        } catch (Exception e) {
            throw new IllegalArgumentException("澄清问题序列化失败", e);
        }
        String content = questions.stream()
                .map(ClarifyQuestion::prompt)
                .collect(Collectors.joining("；"));
        run.setPendingQuestionsJson(json);
        run.setStatus(OutlineDraftStatus.WAITING_ANSWER);
        runStore.recordStep(run, OutlineDraftStepType.CLARIFY, "澄清需求", content);
        runStore.save(run);
    }
}
