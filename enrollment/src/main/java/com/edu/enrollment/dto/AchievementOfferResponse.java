package com.edu.enrollment.dto;

public record AchievementOfferResponse(
        Long courseId,
        String achievementCode,
        String achievementTitle,
        String description
) {}
