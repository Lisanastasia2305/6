package com.edu.achievement.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "achievements")
public class AchievementEntity {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long enrollmentId;

    @Column(nullable = false) private Long userId;
    @Column(nullable = false) private Long courseId;
    @Column(nullable = false) private String achievementCode;
    @Column(nullable = false) private String achievementTitle;
    @Column(nullable = false) private String status;
    @Column(nullable = false) private String actionType;
    private String sourceEventId;

    @Column(nullable = false) private Instant createdAt = Instant.now();

    public AchievementEntity() {}

    public AchievementEntity(Long enrollmentId, Long userId, Long courseId,
                             String achievementCode, String achievementTitle,
                             String status, String actionType, String sourceEventId) {
        this.enrollmentId = enrollmentId;
        this.userId = userId;
        this.courseId = courseId;
        this.achievementCode = achievementCode;
        this.achievementTitle = achievementTitle;
        this.status = status;
        this.actionType = actionType;
        this.sourceEventId = sourceEventId;
    }

    public Long getId() { return id; }
    public Long getEnrollmentId() { return enrollmentId; }
    public Long getUserId() { return userId; }
    public Long getCourseId() { return courseId; }
    public String getAchievementCode() { return achievementCode; }
    public String getAchievementTitle() { return achievementTitle; }
    public String getStatus() { return status; }
    public String getActionType() { return actionType; }
    public String getSourceEventId() { return sourceEventId; }
    public Instant getCreatedAt() { return createdAt; }
}
