package com.edu.achievement.dto;

import com.edu.achievement.domain.AchievementEntity;
import java.time.Instant;

public record AchievementResponse(
        Long id, Long enrollmentId, Long userId, Long courseId,
        String achievementCode, String achievementTitle,
        String status, String actionType, String sourceEventId, Instant createdAt
) {
    public static AchievementResponse fromEntity(AchievementEntity e) {
        return new AchievementResponse(
                e.getId(), e.getEnrollmentId(), e.getUserId(), e.getCourseId(),
                e.getAchievementCode(), e.getAchievementTitle(),
                e.getStatus(), e.getActionType(), e.getSourceEventId(), e.getCreatedAt());
    }
}
