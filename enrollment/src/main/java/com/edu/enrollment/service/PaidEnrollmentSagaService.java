package com.edu.enrollment.service;

import com.edu.enrollment.config.RabbitConfig;
import com.edu.enrollment.domain.*;
import com.edu.enrollment.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class PaidEnrollmentSagaService {

    private static final Logger log = LoggerFactory.getLogger(PaidEnrollmentSagaService.class);

    private final EnrollmentRepository enrollmentRepository;
    private final SagaInstanceRepository sagaRepository;
    private final SagaTransitionLogRepository logRepository;
    private final SagaProcessedReplyRepository processedReplyRepository;
    private final OutboxEventRepository outboxRepository;
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;
    private final boolean isPostgres;

    private final AtomicLong defaultPaymentTimeoutMs;
    private final AtomicInteger maxCompensationAttempts;

    public PaidEnrollmentSagaService(
            EnrollmentRepository enrollmentRepository,
            SagaInstanceRepository sagaRepository,
            SagaTransitionLogRepository logRepository,
            SagaProcessedReplyRepository processedReplyRepository,
            OutboxEventRepository outboxRepository,
            EntityManager entityManager,
            ObjectMapper objectMapper,
            DataSource dataSource,
            @Value("${saga.payment-timeout-ms:2000}") long paymentTimeoutMs,
            @Value("${saga.max-compensation-attempts:3}") int maxCompAttempts) {
        this.enrollmentRepository = enrollmentRepository;
        this.sagaRepository = sagaRepository;
        this.logRepository = logRepository;
        this.processedReplyRepository = processedReplyRepository;
        this.outboxRepository = outboxRepository;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
        this.defaultPaymentTimeoutMs = new AtomicLong(paymentTimeoutMs);
        this.maxCompensationAttempts = new AtomicInteger(maxCompAttempts);
        boolean pg = false;
        try (Connection conn = dataSource.getConnection()) {
            pg = conn.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
        } catch (Exception ignored) {}
        this.isPostgres = pg;
    }

    public record StartPaidEnrollmentRequest(
            Long courseId,
            Long userId,
            BigDecimal amount,
            String paymentMode,
            Long paymentDelayMs,
            Long paymentTimeoutMs
    ) {}

    public void configure(Long paymentTimeoutMs, Integer maxCompensationAttempts) {
        if (paymentTimeoutMs != null) this.defaultPaymentTimeoutMs.set(paymentTimeoutMs);
        if (maxCompensationAttempts != null) this.maxCompensationAttempts.set(maxCompensationAttempts);
    }

    public Map<String, Object> configState() {
        return Map.of(
                "defaultPaymentTimeoutMs", defaultPaymentTimeoutMs.get(),
                "maxCompensationAttempts", maxCompensationAttempts.get()
        );
    }

    @Transactional
    public Map<String, Object> startPaidEnrollment(String idempotencyKey, StartPaidEnrollmentRequest req) {
        String requestHash = "courseId=" + req.courseId() + ";userId=" + req.userId();
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            if (isPostgres) {
                entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                        .setParameter("key", "paid:" + idempotencyKey)
                        .getSingleResult();
            }
            Optional<SagaInstanceEntity> existing = sagaRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                SagaInstanceEntity s = existing.get();
                if (s.getRequestHash() != null && !s.getRequestHash().equals(requestHash)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Idempotency-Key already used with different paid enrollment parameters");
                }
                return toSagaSummary(s);
            }
        }

        BigDecimal amount = req.amount() != null ? req.amount() : new BigDecimal("12000.00");
        EnrollmentEntity enrollment = enrollmentRepository.saveAndFlush(
                new EnrollmentEntity(req.courseId(), req.userId(), "PENDING", true));

        UUID sagaId = UUID.randomUUID();
        SagaInstanceEntity saga = new SagaInstanceEntity(
                sagaId, enrollment.getId(), req.courseId(), req.userId(), amount,
                (idempotencyKey != null && !idempotencyKey.isBlank()) ? idempotencyKey : null,
                requestHash
        );
        saga.setPaymentModeOverride(req.paymentMode());
        saga.setPaymentDelayMsOverride(req.paymentDelayMs());
        saga.setPaymentTimeoutMs(req.paymentTimeoutMs() != null ? req.paymentTimeoutMs() : defaultPaymentTimeoutMs.get());
        sagaRepository.save(saga);
        // запись в журнал
        logTransition(sagaId, null, SagaState.NEW.name(), "Paid enrollment Saga created", null);

        // В одной локальной транзакции: NEW -> RESERVING + outbox ReserveSeatCommand
        String reserveCmdId = UUID.randomUUID().toString();
        saga.setState(SagaState.RESERVING);
        saga.setReserveCommandId(reserveCmdId);
        sagaRepository.save(saga);
        logTransition(sagaId, SagaState.NEW.name(), SagaState.RESERVING.name(),
                "Enqueued ReserveSeatCommand to catalog-service", reserveCmdId);

        enqueueSagaOutbox(reserveCmdId, "ReserveSeatCommand", RabbitConfig.CATALOG_COMMANDS_RK, Map.of(
                "commandType", "ReserveSeatCommand",
                "commandId", reserveCmdId,
                "sagaId", sagaId.toString(),
                "enrollmentId", enrollment.getId(),
                "courseId", req.courseId(),
                "userId", req.userId()
        ));

        return toSagaSummary(saga);
    }

    //задание 4
    @Transactional
    public void handleReply(JsonNode node) {
        String replyType = node.path("replyType").asText("");
        String commandId = node.path("commandId").asText("");
        String sagaIdStr = node.path("sagaId").asText("");
        int attempt = node.path("attempt").asInt(1);

        if (sagaIdStr.isBlank() || commandId.isBlank()) return;
        UUID sagaId = UUID.fromString(sagaIdStr);

        String dedupKey = "PaymentRefundFailedReply".equals(replyType)
                ? sagaId + ":" + commandId + ":" + replyType + ":" + attempt
                : sagaId + ":" + commandId + ":" + replyType;

        if (processedReplyRepository.existsById(dedupKey)) {
            log.info("Duplicate Saga reply ignored (dedupKey={})", dedupKey);
            return;  //дубль ответа -игнорируем
        }
        processedReplyRepository.saveAndFlush(new SagaProcessedReplyEntity(dedupKey));

        SagaInstanceEntity saga = sagaRepository.findByIdForUpdate(sagaId).orElse(null);
        if (saga == null) return;

        switch (replyType) {
            case "SeatReservedReply" -> onSeatReserved(saga, node, commandId);
            case "SeatReservationFailedReply" -> onSeatReservationFailed(saga, commandId);
            case "PaymentSucceededReply" -> onPaymentSucceeded(saga, commandId);  //успешная оплата
            case "PaymentDeclinedReply" -> onPaymentDeclined(saga, commandId);
            case "SeatReleasedReply" -> onSeatReleased(saga, commandId);
            case "PaymentRefundedReply" -> onPaymentRefunded(saga, commandId);
            case "PaymentRefundFailedReply" -> onPaymentRefundFailed(saga, commandId); //обработка неудачного возврата (задание 7)
            default -> log.warn("Unknown Saga replyType={}", replyType);
        }
    }

    private void onSeatReserved(SagaInstanceEntity saga, JsonNode node, String commandId) {
        if (saga.getState() != SagaState.RESERVING) return;

        saga.setSeatReserved(true);
        if (node.has("price") && !node.get("price").isNull()) {
            saga.setAmount(new BigDecimal(node.path("price").asText(saga.getAmount().toPlainString())));
        }

        String debitCmdId = UUID.randomUUID().toString();
        long timeoutMs = saga.getPaymentTimeoutMs() != null ? saga.getPaymentTimeoutMs() : defaultPaymentTimeoutMs.get();
        saga.setState(SagaState.DEBITING);
        saga.setDebitCommandId(debitCmdId);
        saga.setDebitDeadlineAt(Instant.now().plusMillis(timeoutMs));
        sagaRepository.save(saga);

        logTransition(saga.getSagaId(), SagaState.RESERVING.name(), SagaState.DEBITING.name(),
                "Seat reserved; enqueued DebitPaymentCommand (timeout=" + timeoutMs + "ms)", debitCmdId);

        Map<String, Object> cmd = new LinkedHashMap<>();
        cmd.put("commandType", "DebitPaymentCommand");
        cmd.put("commandId", debitCmdId);
        cmd.put("sagaId", saga.getSagaId().toString());
        cmd.put("enrollmentId", saga.getEnrollmentId());
        cmd.put("userId", saga.getUserId());
        cmd.put("amount", saga.getAmount());
        if (saga.getPaymentModeOverride() != null) cmd.put("paymentMode", saga.getPaymentModeOverride());
        if (saga.getPaymentDelayMsOverride() != null) cmd.put("paymentDelayMs", saga.getPaymentDelayMsOverride());

        enqueueSagaOutbox(debitCmdId, "DebitPaymentCommand", RabbitConfig.PAYMENT_COMMANDS_RK, cmd);
    }

    private void onSeatReservationFailed(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() != SagaState.RESERVING) return;
        saga.setState(SagaState.CANCELLED);
        sagaRepository.save(saga);
        updateEnrollmentStatus(saga.getEnrollmentId(), "CANCELLED");
        logTransition(saga.getSagaId(), SagaState.RESERVING.name(), SagaState.CANCELLED.name(),
                "Seat reservation failed; Saga CANCELLED", commandId);
    }

    private void onPaymentSucceeded(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() == SagaState.DEBITING) {
            saga.setPaymentOutcomeKnown(true);
            saga.setPaymentDebited(true);
            saga.setState(SagaState.CONFIRMED);

            String confirmedEventId = UUID.randomUUID().toString();
            saga.setConfirmedEventId(confirmedEventId);
            sagaRepository.save(saga);
            updateEnrollmentStatus(saga.getEnrollmentId(), "CONFIRMED");

            logTransition(saga.getSagaId(), SagaState.DEBITING.name(), SagaState.CONFIRMED.name(),
                    "Payment succeeded; enqueued EnrollmentConfirmed event", confirmedEventId);

            enqueueSagaOutbox(confirmedEventId, "EnrollmentConfirmed", RabbitConfig.ENROLLMENT_CONFIRMED_RK, Map.of(
                    "eventId", confirmedEventId,
                    "eventType", "EnrollmentConfirmed",
                    "sagaId", saga.getSagaId().toString(),
                    "enrollmentId", saga.getEnrollmentId(),
                    "courseId", saga.getCourseId(),
                    "userId", saga.getUserId(),
                    "occurredAt", Instant.now().toString()
            ));
            return;
        }

        if (saga.getState() == SagaState.COMPENSATING) {
            // Задание 6: позднее подтверждение оплаты после начала отмены -> обязательный возврат!
            saga.setPaymentOutcomeKnown(true);
            saga.setPaymentDebited(true);
            saga.setNeedRefund(true);
            if (saga.getRefundCommandId() == null) {
                saga.setRefundCommandId(UUID.randomUUID().toString());
            }
            sagaRepository.save(saga);

            logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.COMPENSATING.name(),
                    "Late PaymentSucceeded received during COMPENSATING; enqueued RefundPaymentCommand",
                    saga.getRefundCommandId());

            enqueueRefundCommand(saga, 1);
        }
    }

    //здесь все методы обработчики для 4 задания
    private void onPaymentDeclined(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() == SagaState.DEBITING) {
            saga.setPaymentOutcomeKnown(true);
            saga.setPaymentDebited(false);
            saga.setNeedReleaseSeat(saga.isSeatReserved());
            saga.setNeedRefund(false);
            saga.setState(SagaState.COMPENSATING);

            String releaseCmdId = UUID.randomUUID().toString();
            saga.setReleaseCommandId(releaseCmdId);
            sagaRepository.save(saga);

            logTransition(saga.getSagaId(), SagaState.DEBITING.name(), SagaState.COMPENSATING.name(),
                    "Payment declined; enqueued ReleaseSeatCommand", releaseCmdId);

            enqueueReleaseSeatCommand(saga);
            return;
        }

        if (saga.getState() == SagaState.COMPENSATING) {
            saga.setPaymentOutcomeKnown(true);
            saga.setPaymentDebited(false);
            saga.setNeedRefund(false);
            sagaRepository.save(saga);
            logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.COMPENSATING.name(),
                    "Late PaymentDeclined received; refund not required", commandId);
            tryCompleteCancellation(saga, commandId);
        }
    }

    private void onSeatReleased(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() != SagaState.COMPENSATING) return;
        saga.setSeatReleased(true);
        sagaRepository.save(saga);
        logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.COMPENSATING.name(),
                "Seat release confirmed by catalog-service", commandId);
        tryCompleteCancellation(saga, commandId);
    }

    private void onPaymentRefunded(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() != SagaState.COMPENSATING) return;
        saga.setPaymentRefunded(true);
        saga.setNextCompensationRetryAt(null);
        sagaRepository.save(saga);
        logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.COMPENSATING.name(),
                "Payment refund confirmed by payment-service", commandId);
        tryCompleteCancellation(saga, commandId);
    }

    private void onPaymentRefundFailed(SagaInstanceEntity saga, String commandId) {
        if (saga.getState() != SagaState.COMPENSATING) return;

        int attempts = saga.getCompensationAttempts() + 1;
        saga.setCompensationAttempts(attempts);
        int limit = maxCompensationAttempts.get();

        if (attempts >= limit) {
            saga.setState(SagaState.MANUAL_REVIEW);
            saga.setNextCompensationRetryAt(null);
            sagaRepository.save(saga);
            updateEnrollmentStatus(saga.getEnrollmentId(), "MANUAL_REVIEW");

            logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.MANUAL_REVIEW.name(),
                    "Refund failed " + attempts + "/" + limit + " times; escalated to MANUAL_REVIEW", commandId);
        } else {
            saga.setNextCompensationRetryAt(Instant.now().plusMillis(700));
            sagaRepository.save(saga);

            logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.COMPENSATING.name(),
                    "Refund failed attempt " + attempts + "/" + limit + "; scheduled retry with same commandId", commandId);
        }
    }

    private void tryCompleteCancellation(SagaInstanceEntity saga, String commandId) {
        boolean seatDone = !saga.isNeedReleaseSeat() || saga.isSeatReleased();
        boolean paymentDone = saga.isPaymentOutcomeKnown() && (!saga.isNeedRefund() || saga.isPaymentRefunded());
        if (seatDone && paymentDone) {
            saga.setState(SagaState.CANCELLED);
            sagaRepository.save(saga);
            updateEnrollmentStatus(saga.getEnrollmentId(), "CANCELLED");

            logTransition(saga.getSagaId(), SagaState.COMPENSATING.name(), SagaState.CANCELLED.name(),
                    "All required compensations confirmed; Saga CANCELLED", commandId);
        }
    }
    
    //повтор возврата
    @Scheduled(fixedDelay = 250)
    @Transactional
    public void processTimeoutsAndCompensationRetries() {
        Instant now = Instant.now();

        List<SagaInstanceEntity> timedOutSagas = sagaRepository.findByStateAndDebitDeadlineAtBefore(SagaState.DEBITING, now);
        for (SagaInstanceEntity candidate : timedOutSagas) {
            SagaInstanceEntity saga = sagaRepository.findByIdForUpdate(candidate.getSagaId()).orElse(null);
            if (saga == null || saga.getState() != SagaState.DEBITING) continue;

            saga.setTimedOut(true);
            saga.setNeedReleaseSeat(saga.isSeatReserved());
            saga.setState(SagaState.COMPENSATING);
            String releaseCmdId = UUID.randomUUID().toString();
            saga.setReleaseCommandId(releaseCmdId);
            sagaRepository.save(saga);

            logTransition(saga.getSagaId(), SagaState.DEBITING.name(), SagaState.COMPENSATING.name(),
                    "Payment timeout exceeded; enqueued ReleaseSeatCommand and awaiting payment outcome", releaseCmdId);

            enqueueReleaseSeatCommand(saga);
        }

        List<SagaInstanceEntity> retrySagas = sagaRepository.findByStateAndNextCompensationRetryAtBefore(SagaState.COMPENSATING, now);
        for (SagaInstanceEntity candidate : retrySagas) {
            SagaInstanceEntity saga = sagaRepository.findByIdForUpdate(candidate.getSagaId()).orElse(null);
            if (saga == null || saga.getState() != SagaState.COMPENSATING || saga.getNextCompensationRetryAt() == null) continue;

            saga.setNextCompensationRetryAt(null);
            sagaRepository.save(saga);
            enqueueRefundCommand(saga, saga.getCompensationAttempts() + 1);
        }
    }

    @Transactional
    public Map<String, Object> replayCommand(UUID sagaId, String type) {
        SagaInstanceEntity saga = sagaRepository.findById(sagaId).orElseThrow();
        if ("RESERVE".equalsIgnoreCase(type) && saga.getReserveCommandId() != null) {
            enqueueSagaOutbox(saga.getReserveCommandId(), "ReserveSeatCommand", RabbitConfig.CATALOG_COMMANDS_RK, Map.of(
                    "commandType", "ReserveSeatCommand",
                    "commandId", saga.getReserveCommandId(),
                    "sagaId", saga.getSagaId().toString(),
                    "enrollmentId", saga.getEnrollmentId(),
                    "courseId", saga.getCourseId(),
                    "userId", saga.getUserId()
            ));
            return Map.of("replayed", "ReserveSeatCommand", "commandId", saga.getReserveCommandId());
        }
        if ("DEBIT".equalsIgnoreCase(type) && saga.getDebitCommandId() != null) {
            enqueueSagaOutbox(saga.getDebitCommandId(), "DebitPaymentCommand", RabbitConfig.PAYMENT_COMMANDS_RK, Map.of(
                    "commandType", "DebitPaymentCommand",
                    "commandId", saga.getDebitCommandId(),
                    "sagaId", saga.getSagaId().toString(),
                    "enrollmentId", saga.getEnrollmentId(),
                    "userId", saga.getUserId(),
                    "amount", saga.getAmount()
            ));
            return Map.of("replayed", "DebitPaymentCommand", "commandId", saga.getDebitCommandId());
        }
        if ("CONFIRMED".equalsIgnoreCase(type) && saga.getConfirmedEventId() != null) {
            enqueueSagaOutbox(saga.getConfirmedEventId(), "EnrollmentConfirmed", RabbitConfig.ENROLLMENT_CONFIRMED_RK, Map.of(
                    "eventId", saga.getConfirmedEventId(),
                    "eventType", "EnrollmentConfirmed",
                    "sagaId", saga.getSagaId().toString(),
                    "enrollmentId", saga.getEnrollmentId(),
                    "courseId", saga.getCourseId(),
                    "userId", saga.getUserId(),
                    "occurredAt", Instant.now().toString()
            ));
            return Map.of("replayed", "EnrollmentConfirmed", "eventId", saga.getConfirmedEventId());
        }
        return Map.of("error", "Command not available for replay");
    }

    @Transactional
    public Map<String, Object> replayReply(UUID sagaId, String replyType) {
        SagaInstanceEntity saga = sagaRepository.findById(sagaId).orElseThrow();
        String cmdId = "SeatReservedReply".equals(replyType) ? saga.getReserveCommandId() : saga.getDebitCommandId();
        enqueueSagaOutbox(cmdId, replyType, RabbitConfig.SAGA_REPLIES_RK, Map.of(
                "replyType", replyType,
                "commandId", cmdId,
                "sagaId", saga.getSagaId().toString(),
                "success", true,
                "attempt", 1,
                "detail", "Simulated duplicate reply"
        ));
        return Map.of("replayedReply", replyType, "commandId", cmdId);
    }

    private void enqueueReleaseSeatCommand(SagaInstanceEntity saga) {
        enqueueSagaOutbox(saga.getReleaseCommandId(), "ReleaseSeatCommand", RabbitConfig.CATALOG_COMMANDS_RK, Map.of(
                "commandType", "ReleaseSeatCommand",
                "commandId", saga.getReleaseCommandId(),
                "originalReserveCommandId", saga.getReserveCommandId(),
                "sagaId", saga.getSagaId().toString(),
                "enrollmentId", saga.getEnrollmentId(),
                "courseId", saga.getCourseId(),
                "userId", saga.getUserId()
        ));
    }

    private void enqueueRefundCommand(SagaInstanceEntity saga, int attempt) {
        enqueueSagaOutbox(saga.getRefundCommandId(), "RefundPaymentCommand", RabbitConfig.PAYMENT_COMMANDS_RK, Map.of(
                "commandType", "RefundPaymentCommand",
                "commandId", saga.getRefundCommandId(),
                "originalDebitCommandId", saga.getDebitCommandId(),
                "sagaId", saga.getSagaId().toString(),
                "attempt", attempt
        ));
    }

    private void enqueueSagaOutbox(String commandId, String eventType, String routingKey, Map<String, Object> payload) {
        try {
            outboxRepository.save(new OutboxEventEntity(
                    UUID.randomUUID(), commandId, eventType,
                    RabbitConfig.SAGA_EXCHANGE, routingKey, objectMapper.writeValueAsString(payload)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void updateEnrollmentStatus(Long enrollmentId, String status) {
        enrollmentRepository.findById(enrollmentId).ifPresent(e -> {
            e.setStatus(status);
            enrollmentRepository.save(e);
        });
    }

    private void logTransition(UUID sagaId, String fromState, String toState, String reason, String commandId) {
        logRepository.save(new SagaTransitionLogEntity(sagaId, fromState, toState, reason, commandId));
    }

    public SagaInstanceEntity findEntity(UUID sagaId) {
        return sagaRepository.findById(sagaId).orElse(null);
    }

    public Map<String, Object> getSagaDetails(UUID sagaId) {
        SagaInstanceEntity saga = sagaRepository.findById(sagaId).orElse(null);
        if (saga == null) return null;
        Map<String, Object> res = toSagaSummary(saga);
        res.put("enrollmentStatus", enrollmentRepository.findById(saga.getEnrollmentId())
                .map(EnrollmentEntity::getStatus).orElse("UNKNOWN"));
        res.put("transitions", logRepository.findBySagaIdOrderByIdAsc(sagaId));
        return res;
    }

    public Map<String, Object> toSagaSummary(SagaInstanceEntity s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sagaId", s.getSagaId().toString());
        m.put("enrollmentId", s.getEnrollmentId());
        m.put("courseId", s.getCourseId());
        m.put("userId", s.getUserId());
        m.put("amount", s.getAmount());
        m.put("state", s.getState().name());
        m.put("seatReserved", s.isSeatReserved());
        m.put("seatReleased", s.isSeatReleased());
        m.put("paymentOutcomeKnown", s.isPaymentOutcomeKnown());
        m.put("paymentDebited", s.isPaymentDebited());
        m.put("paymentRefunded", s.isPaymentRefunded());
        m.put("timedOut", s.isTimedOut());
        m.put("compensationAttempts", s.getCompensationAttempts());
        m.put("reserveCommandId", s.getReserveCommandId());
        m.put("debitCommandId", s.getDebitCommandId());
        m.put("releaseCommandId", s.getReleaseCommandId());
        m.put("refundCommandId", s.getRefundCommandId());
        m.put("confirmedEventId", s.getConfirmedEventId());
        return m;
    }
}
