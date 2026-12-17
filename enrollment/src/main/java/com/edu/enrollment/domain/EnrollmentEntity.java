package com.edu.enrollment.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "enrollments")
public class EnrollmentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long courseId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private String status = "ACTIVE"; // ACTIVE (free) | PENDING, CONFIRMED, CANCELLED, MANUAL_REVIEW (paid)

    @Column(nullable = false)
    private boolean paid = false;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public EnrollmentEntity() {}

    public EnrollmentEntity(Long courseId, Long userId) {
        this.courseId = courseId;
        this.userId = userId;
        this.status = "ACTIVE";
        this.paid = false;
    }

    public EnrollmentEntity(Long courseId, Long userId, String status, boolean paid) {
        this.courseId = courseId;
        this.userId = userId;
        this.status = status;
        this.paid = paid;
    }

    public Long getId() { return id; }
    public Long getCourseId() { return courseId; }
    public Long getUserId() { return userId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isPaid() { return paid; }
    public Instant getCreatedAt() { return createdAt; }
}
