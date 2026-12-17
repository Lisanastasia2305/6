package com.edu.enrollment.dto;

import java.math.BigDecimal;

public record SubscriptionOfferResponse(
    Long courseId,
    String courseTitle,
    BigDecimal standardPrice,
    BigDecimal premiumPrice,
    String description
) {}
