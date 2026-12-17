package com.edu.achievement.dto;

public record AchievementOfferResponse(
        Long courseId, String achievementCode, String achievementTitle, String description
) {}
