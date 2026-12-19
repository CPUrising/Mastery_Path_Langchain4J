package com.masterypath.coach.dto;

import jakarta.validation.constraints.NotBlank;

public record CoachStartRequest(@NotBlank String pathId,
                                @NotBlank String knowledgePointId,
                                boolean defer) {
}
