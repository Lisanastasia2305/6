package com.edu.enrollment.domain;

public enum SagaState {
    NEW,
    RESERVING,
    DEBITING,
    CONFIRMED,
    COMPENSATING,
    CANCELLED,
    MANUAL_REVIEW
}
