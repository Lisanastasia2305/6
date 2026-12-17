package com.edu.enrollment.dto;

import java.math.BigDecimal;

/**
 * Ответ API 2.0 (Вариант 1 — Достижения):
 * сохраняет поля курса из API 1.0 и добавляет availableAchievement и achievementAvailable.
 */
public record EnrollmentOfferV2Response(
        Long courseId,
        String title,
        BigDecimal price,
        AchievementOfferResponse availableAchievement,
        boolean achievementAvailable
) {}
