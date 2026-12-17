package com.edu.enrollment.dto;

import java.util.UUID;

public record EnrollmentCreatedEvent(UUID eventId, Long enrollmentId, Long courseId, Long userId) {}
