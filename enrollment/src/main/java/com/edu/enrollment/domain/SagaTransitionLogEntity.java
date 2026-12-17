package com.edu.enrollment.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saga_transition_logs")
public class SagaTransitionLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private UUID sagaId;

    private String fromState;

    @Column(nullable = false)
    private String toState;

    @Column(nullable = false)
    private String reason;

    private String commandId;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public SagaTransitionLogEntity() {}

    public SagaTransitionLogEntity(UUID sagaId, String fromState, String toState, String reason, String commandId) {
        this.sagaId = sagaId;
        this.fromState = fromState;
        this.toState = toState;
        this.reason = reason;
        this.commandId = commandId;
    }

    public Long getId() { return id; }
    public UUID getSagaId() { return sagaId; } // к какой относится
    public String getFromState() { return fromState; } //из какого состояния
    public String getToState() { return toState; } //в каком состояние
    public String getReason() { return reason; } 
    public String getCommandId() { return commandId; }  //какой командой вызван переход
    public Instant getCreatedAt() { return createdAt; } //таймстемп
}
