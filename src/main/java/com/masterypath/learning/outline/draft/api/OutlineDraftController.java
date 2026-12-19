package com.masterypath.learning.outline.draft.api;

import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.outline.draft.dto.OutlineDraftView;
import com.masterypath.learning.outline.draft.dto.ReviseRequest;
import com.masterypath.learning.outline.draft.dto.SubmitAnswersRequest;
import com.masterypath.learning.outline.draft.service.OutlineDraftService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class OutlineDraftController {

    private final OutlineDraftService draftService;

    @PostMapping("/paths/{pathId}/outline/draft")
    public OutlineDraftView start(@PathVariable String pathId) {
        return draftService.start(pathId);
    }

    @GetMapping("/paths/{pathId}/outline/draft")
    public ResponseEntity<OutlineDraftView> latest(@PathVariable String pathId) {
        return draftService.latest(pathId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/outline-drafts/{runId}")
    public OutlineDraftView view(@PathVariable String runId) {
        return draftService.view(runId);
    }

    @PostMapping("/outline-drafts/{runId}/answers")
    public OutlineDraftView answer(@PathVariable String runId,
                                   @Valid @RequestBody SubmitAnswersRequest request) {
        return draftService.answer(runId, request);
    }

    @PostMapping("/outline-drafts/{runId}/revise")
    public OutlineDraftView revise(@PathVariable String runId,
                                   @Valid @RequestBody ReviseRequest request) {
        return draftService.revise(runId, request);
    }

    @PostMapping("/outline-drafts/{runId}/confirm")
    public PathView confirm(@PathVariable String runId) {
        return draftService.confirm(runId);
    }

    @PostMapping("/outline-drafts/{runId}/stop")
    public OutlineDraftView stop(@PathVariable String runId) {
        return draftService.stop(runId);
    }
}
