package com.edu.enrollment.service;

import com.edu.enrollment.config.RabbitConfig;
import com.edu.enrollment.domain.EnrollmentEntity;
import com.edu.enrollment.domain.IdempotencyRecordEntity;
import com.edu.enrollment.domain.OutboxEventEntity;
import com.edu.enrollment.dto.CreateEnrollmentRequest;
import com.edu.enrollment.dto.EnrollmentCreatedEvent;
import com.edu.enrollment.dto.EnrollmentResponse;
import com.edu.enrollment.repository.EnrollmentRepository;
import com.edu.enrollment.repository.IdempotencyRecordRepository;
import com.edu.enrollment.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Optional;
import java.util.UUID;

@Service
public class EnrollmentCommandService {

    private final EnrollmentRepository enrollmentRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final OutboxEventRepository outboxRepository;
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;
    private final boolean isPostgres;

    public EnrollmentCommandService(
            EnrollmentRepository enrollmentRepository,
            IdempotencyRecordRepository idempotencyRepository,
            OutboxEventRepository outboxRepository,
            EntityManager entityManager,
            ObjectMapper objectMapper,
            DataSource dataSource) {
        this.enrollmentRepository = enrollmentRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.outboxRepository = outboxRepository;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
        boolean pg = false;
        try (Connection conn = dataSource.getConnection()) {
            pg = conn.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
        } catch (Exception ignored) {}
        this.isPostgres = pg;
    }

    @Transactional
    public EnrollmentResponse createEnrollment(String idempotencyKey, CreateEnrollmentRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }
        if (isPostgres) {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                    .setParameter("key", idempotencyKey)
                    .getSingleResult();
        }
        String requestHash = "courseId=" + request.courseId() + ";userId=" + request.userId();
        Optional<IdempotencyRecordEntity> existing = idempotencyRepository.findById(idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecordEntity record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency-Key already used with different request parameters");
            }
            try {
                return objectMapper.readValue(record.getResponseJson(), EnrollmentResponse.class);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        try {
            EnrollmentEntity enrollment = enrollmentRepository.saveAndFlush(
                    new EnrollmentEntity(request.courseId(), request.userId()));
            UUID eventId = UUID.randomUUID();
            EnrollmentCreatedEvent payload = new EnrollmentCreatedEvent(
                    eventId, enrollment.getId(), enrollment.getCourseId(), enrollment.getUserId());
            String routingKey = (request.customRoutingKey() != null && !request.customRoutingKey().isBlank())
                    ? request.customRoutingKey()
                    : RabbitConfig.ROUTING_KEY;
            outboxRepository.saveAndFlush(new OutboxEventEntity(
                    eventId, eventId.toString(), "EnrollmentCreated",
                    RabbitConfig.EXCHANGE_NAME, routingKey, objectMapper.writeValueAsString(payload)));

            EnrollmentResponse response = new EnrollmentResponse(
                    enrollment.getId(), eventId, enrollment.getCourseId(), enrollment.getUserId(), enrollment.getCreatedAt());
            idempotencyRepository.saveAndFlush(new IdempotencyRecordEntity(
                    idempotencyKey, requestHash, objectMapper.writeValueAsString(response)));

            if (Boolean.TRUE.equals(request.failBeforeCommit())) {
                throw new IllegalStateException("Simulated failure before transaction commit");
            }
            return response;
        } catch (ResponseStatusException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
