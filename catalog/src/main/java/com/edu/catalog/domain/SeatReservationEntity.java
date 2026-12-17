package com.edu.catalog.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "seat_reservations")
public class SeatReservationEntity {

    @Id
    @Column(length = 64)
    private String reserveCommandId;

    @Column(length = 64, unique = true)
    private String releaseCommandId;

    @Column(nullable = false, length = 64)
    private String sagaId;

    @Column(nullable = false)
    private Long courseId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private String status; // RESERVED, FAILED, RELEASED

    @Column(nullable = false)
    private Instant createdAt;

    private Instant releasedAt;

    public SeatReservationEntity() {}

    public SeatReservationEntity(String reserveCommandId, String sagaId, Long courseId, Long userId, String status) {
        this.reserveCommandId = reserveCommandId;
        this.sagaId = sagaId;
        this.courseId = courseId;
        this.userId = userId;
        this.status = status;
        this.createdAt = Instant.now();
    }

    public String getReserveCommandId() { return reserveCommandId; }
    public String getReleaseCommandId() { return releaseCommandId; }
    public void setReleaseCommandId(String releaseCommandId) { this.releaseCommandId = releaseCommandId; }
    public String getSagaId() { return sagaId; }
    public Long getCourseId() { return courseId; }
    public Long getUserId() { return userId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReleasedAt() { return releasedAt; }
    public void setReleasedAt(Instant releasedAt) { this.releasedAt = releasedAt; }
}
