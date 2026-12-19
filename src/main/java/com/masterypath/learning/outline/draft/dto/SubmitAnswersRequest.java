package com.masterypath.learning.outline.draft.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.Map;

public record SubmitAnswersRequest(@NotEmpty Map<String, String> answers) {
}
