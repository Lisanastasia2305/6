package com.edu.enrollment.dto;

import jakarta.validation.constraints.NotNull;

public record CreateEnrollmentRequest(
    @NotNull Long courseId,
    @NotNull Long userId,
    String customRoutingKey,
    Boolean failBeforeCommit,
    Boolean simulateLostResponse
) {}
