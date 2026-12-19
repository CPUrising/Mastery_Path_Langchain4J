package com.masterypath.coach.api;

import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStartRequest;
import com.masterypath.coach.service.CoachService;
import com.masterypath.learning.dto.AttemptRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/coach")
public class CoachController {

    public record ReplaceQuestionRequest(@Size(max = 4000) String feedback) {
    }

    private final CoachService coachService;

    @PostMapping("/runs")
    public CoachRunView start(@Valid @RequestBody CoachStartRequest request) {
        return coachService.start(request);
    }

    @GetMapping("/runs/{runId}")
    public CoachRunView get(@PathVariable String runId) {
        return coachService.view(runId);
    }

    @GetMapping("/runs/latest")
    public ResponseEntity<CoachRunView> latest(@RequestParam String pathId,
                                               @RequestParam String knowledgePointId) {
        return coachService.latest(pathId, knowledgePointId)
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/runs/{runId}/questions/{questionId}/attempts")
    public CoachRunView answer(@PathVariable String runId, @PathVariable String questionId,
                               @Valid @RequestBody AttemptRequest request) {
        return coachService.answer(runId, questionId, request.answer());
    }

    @PostMapping("/runs/{runId}/questions/{questionId}/replace")
    public CoachRunView replace(@PathVariable String runId, @PathVariable String questionId,
                                @Valid @RequestBody ReplaceQuestionRequest request) {
        return coachService.replaceQuestion(runId, questionId, request.feedback());
    }

    @PostMapping("/runs/{runId}/advance")
    public CoachRunView advance(@PathVariable String runId) {
        return coachService.advance(runId);
    }

    @PostMapping("/runs/{runId}/stop")
    public CoachRunView stop(@PathVariable String runId) {
        return coachService.stop(runId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }
}
