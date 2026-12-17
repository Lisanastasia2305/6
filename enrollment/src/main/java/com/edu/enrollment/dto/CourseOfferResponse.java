package com.edu.enrollment.dto;

import java.math.BigDecimal;

/**
 * Точная схема ответа API 1.0 (совпадает с ЛР №4 по полям и значениям).
 */
public record CourseOfferResponse(Long courseId, String title, BigDecimal price) {}
