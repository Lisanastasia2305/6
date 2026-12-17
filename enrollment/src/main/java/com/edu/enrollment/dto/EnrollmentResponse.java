package com.edu.enrollment.dto;

import java.time.Instant;
import java.util.UUID;

public record EnrollmentResponse(Long enrollmentId, UUID eventId, Long courseId, Long userId, Instant createdAt) {}
