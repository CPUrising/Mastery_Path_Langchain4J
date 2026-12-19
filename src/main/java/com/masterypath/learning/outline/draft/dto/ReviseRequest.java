package com.masterypath.learning.outline.draft.dto;

import jakarta.validation.constraints.NotBlank;

public record ReviseRequest(@NotBlank String message) {
}
