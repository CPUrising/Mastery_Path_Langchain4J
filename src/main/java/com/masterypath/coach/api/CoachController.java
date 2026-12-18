package com.masterypath.coach.api;

import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStartRequest;
import com.masterypath.coach.service.CoachService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/coach")
public class CoachController {

    private final CoachService coachService;

    @PostMapping("/runs")
    public CoachRunView start(@Valid @RequestBody CoachStartRequest request) {
        return coachService.start(request);
    }

    @GetMapping("/runs/{runId}")
    public CoachRunView get(@PathVariable String runId) {
        return coachService.view(runId);
    }

    @PostMapping("/runs/{runId}/advance")
    public CoachRunView advance(@PathVariable String runId) {
        return coachService.advance(runId);
    }

    @PostMapping("/runs/{runId}/stop")
    public CoachRunView stop(@PathVariable String runId) {
        return coachService.stop(runId);
    }
}
