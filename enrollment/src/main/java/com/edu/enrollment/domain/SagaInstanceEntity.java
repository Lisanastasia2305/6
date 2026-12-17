package com.edu.enrollment.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saga_instances")
public class SagaInstanceEntity {

    @Id
    private UUID sagaId;

    @Column(nullable = false)
    private Long enrollmentId;

    @Column(nullable = false)
    private Long courseId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING) 
    @Column(nullable = false)
    private SagaState state = SagaState.NEW; //текущее состояние

    @Column(length = 128, unique = true)
    private String idempotencyKey;

    @Column(length = 128)
    private String requestHash;

    @Column(length = 64) private String reserveCommandId;
    @Column(length = 64) private String debitCommandId;
    @Column(length = 64) private String releaseCommandId;
    @Column(length = 64) private String refundCommandId;
    @Column(length = 64) private String confirmedEventId;

    private String paymentModeOverride;
    private Long paymentDelayMsOverride;
    private Long paymentTimeoutMs;

    private Instant debitDeadlineAt;
    private Instant nextCompensationRetryAt;

    private boolean seatReserved;
    private boolean needReleaseSeat;
    private boolean seatReleased;

    private boolean paymentOutcomeKnown;
    private boolean paymentDebited;
    private boolean needRefund;
    private boolean paymentRefunded;
    private boolean timedOut;

    private int compensationAttempts;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    public SagaInstanceEntity() {}

    public SagaInstanceEntity(UUID sagaId, Long enrollmentId, Long courseId, Long userId, BigDecimal amount, String idempotencyKey, String requestHash) {
        this.sagaId = sagaId;
        this.enrollmentId = enrollmentId;
        this.courseId = courseId;
        this.userId = userId;
        this.amount = amount;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    public UUID getSagaId() { return sagaId; }
    public Long getEnrollmentId() { return enrollmentId; }
    public Long getCourseId() { return courseId; }
    public Long getUserId() { return userId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public SagaState getState() { return state; }
    public void setState(SagaState state) { this.state = state; this.updatedAt = Instant.now(); }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public String getReserveCommandId() { return reserveCommandId; }
    public void setReserveCommandId(String reserveCommandId) { this.reserveCommandId = reserveCommandId; }
    public String getDebitCommandId() { return debitCommandId; }
    public void setDebitCommandId(String debitCommandId) { this.debitCommandId = debitCommandId; }
    public String getReleaseCommandId() { return releaseCommandId; }
    public void setReleaseCommandId(String releaseCommandId) { this.releaseCommandId = releaseCommandId; }
    public String getRefundCommandId() { return refundCommandId; }
    public void setRefundCommandId(String refundCommandId) { this.refundCommandId = refundCommandId; }
    public String getConfirmedEventId() { return confirmedEventId; }
    public void setConfirmedEventId(String confirmedEventId) { this.confirmedEventId = confirmedEventId; }
    public String getPaymentModeOverride() { return paymentModeOverride; }
    public void setPaymentModeOverride(String paymentModeOverride) { this.paymentModeOverride = paymentModeOverride; }
    public Long getPaymentDelayMsOverride() { return paymentDelayMsOverride; }
    public void setPaymentDelayMsOverride(Long paymentDelayMsOverride) { this.paymentDelayMsOverride = paymentDelayMsOverride; }
    public Long getPaymentTimeoutMs() { return paymentTimeoutMs; }
    public void setPaymentTimeoutMs(Long paymentTimeoutMs) { this.paymentTimeoutMs = paymentTimeoutMs; }
    public Instant getDebitDeadlineAt() { return debitDeadlineAt; }  //дедлайн таймаута оплаты (Задание 6)
    public void setDebitDeadlineAt(Instant debitDeadlineAt) { this.debitDeadlineAt = debitDeadlineAt; }
    public Instant getNextCompensationRetryAt() { return nextCompensationRetryAt; }
    public void setNextCompensationRetryAt(Instant nextCompensationRetryAt) { this.nextCompensationRetryAt = nextCompensationRetryAt; } // когда повторять компенсацию (Задание 7)
    public boolean isSeatReserved() { return seatReserved; }
    public void setSeatReserved(boolean seatReserved) { this.seatReserved = seatReserved; }
    public boolean isNeedReleaseSeat() { return needReleaseSeat; }
    public void setNeedReleaseSeat(boolean needReleaseSeat) { this.needReleaseSeat = needReleaseSeat; }
    public boolean isSeatReleased() { return seatReleased; }
    public void setSeatReleased(boolean seatReleased) { this.seatReleased = seatReleased; }
    public boolean isPaymentOutcomeKnown() { return paymentOutcomeKnown; }
    public void setPaymentOutcomeKnown(boolean paymentOutcomeKnown) { this.paymentOutcomeKnown = paymentOutcomeKnown; }
    public boolean isPaymentDebited() { return paymentDebited; }
    public void setPaymentDebited(boolean paymentDebited) { this.paymentDebited = paymentDebited; }
    public boolean isNeedRefund() { return needRefund; }
    public void setNeedRefund(boolean needRefund) { this.needRefund = needRefund; }
    public boolean isPaymentRefunded() { return paymentRefunded; }
    public void setPaymentRefunded(boolean paymentRefunded) { this.paymentRefunded = paymentRefunded; }
    public boolean isTimedOut() { return timedOut; }
    public void setTimedOut(boolean timedOut) { this.timedOut = timedOut; }
    public int getCompensationAttempts() { return compensationAttempts; } //Счетчик попыток возврата (задание 7)
    public void setCompensationAttempts(int compensationAttempts) { this.compensationAttempts = compensationAttempts; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
