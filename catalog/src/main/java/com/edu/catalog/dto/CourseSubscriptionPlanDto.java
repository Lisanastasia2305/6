package com.edu.catalog.dto;

import java.math.BigDecimal;

public record CourseSubscriptionPlanDto(
    Long courseId,
    String courseTitle,
    BigDecimal standardPrice,
    BigDecimal premiumPrice,
    String description
) {}
