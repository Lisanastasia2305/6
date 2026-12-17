package com.edu.achievement.repository;

import com.edu.achievement.domain.AchievementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AchievementRepository extends JpaRepository<AchievementEntity, Long> {
    long countByActionType(String actionType);
}
