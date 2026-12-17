package com.edu.enrollment.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "saga_processed_replies")
public class SagaProcessedReplyEntity {

    @Id
    @Column(length = 160)
    private String dedupKey;

    @Column(nullable = false)
    private Instant processedAt = Instant.now();

    public SagaProcessedReplyEntity() {}
    public SagaProcessedReplyEntity(String dedupKey) { this.dedupKey = dedupKey; }
    public String getDedupKey() { return dedupKey; }
    public Instant getProcessedAt() { return processedAt; }
}
