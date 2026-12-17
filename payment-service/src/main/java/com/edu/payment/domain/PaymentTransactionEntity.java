package com.edu.payment.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payment_transactions")
public class PaymentTransactionEntity {

    @Id
    @Column(length = 64)
    private String debitCommandId;

    @Column(length = 64, unique = true)
    private String refundCommandId;

    @Column(nullable = false, length = 64)
    private String sagaId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private String status; // PAID, DECLINED, REFUNDED

    @Column(nullable = false)
    private Instant createdAt;

    private Instant refundedAt;

    public PaymentTransactionEntity() {}

    public PaymentTransactionEntity(String debitCommandId, String sagaId, Long userId, BigDecimal amount, String status) {
        this.debitCommandId = debitCommandId;
        this.sagaId = sagaId;
        this.userId = userId;
        this.amount = amount;
        this.status = status;
        this.createdAt = Instant.now();
    }

    public String getDebitCommandId() { return debitCommandId; }
    public String getRefundCommandId() { return refundCommandId; }
    public void setRefundCommandId(String refundCommandId) { this.refundCommandId = refundCommandId; }
    public String getSagaId() { return sagaId; }
    public Long getUserId() { return userId; }
    public BigDecimal getAmount() { return amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRefundedAt() { return refundedAt; }
    public void setRefundedAt(Instant refundedAt) { this.refundedAt = refundedAt; }
}
