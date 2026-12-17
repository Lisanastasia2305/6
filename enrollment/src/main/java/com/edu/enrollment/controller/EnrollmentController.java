package com.edu.enrollment.controller;

import com.edu.enrollment.domain.OutboxEventEntity;
import com.edu.enrollment.domain.SagaInstanceEntity;
import com.edu.enrollment.domain.SagaState;
import com.edu.enrollment.dto.*;
import com.edu.enrollment.repository.*;
import com.edu.enrollment.security.AuthPrincipal;
import com.edu.enrollment.security.JwtAuthFilter;
import com.edu.enrollment.service.CatalogIntegrationService;
import com.edu.enrollment.service.EnrollmentCommandService;
import com.edu.enrollment.service.OutboxRelayService;
import com.edu.enrollment.service.PaidEnrollmentSagaService;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api")
public class EnrollmentController {

    private final CatalogIntegrationService catalogService;
    private final EnrollmentCommandService commandService;
    private final PaidEnrollmentSagaService sagaService;
    private final OutboxRelayService relayService;
    private final EnrollmentRepository enrollmentRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final OutboxEventRepository outboxRepository;
    private final SagaInstanceRepository sagaRepository;
    private final SagaTransitionLogRepository logRepository;
    private final SagaProcessedReplyRepository processedReplyRepository;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final MeterRegistry meterRegistry;

    public EnrollmentController(
            CatalogIntegrationService catalogService,
            EnrollmentCommandService commandService,
            PaidEnrollmentSagaService sagaService,
            OutboxRelayService relayService,
            EnrollmentRepository enrollmentRepository,
            IdempotencyRecordRepository idempotencyRepository,
            OutboxEventRepository outboxRepository,
            SagaInstanceRepository sagaRepository,
            SagaTransitionLogRepository logRepository,
            SagaProcessedReplyRepository processedReplyRepository,
            CircuitBreaker catalogCircuitBreaker,
            Bulkhead catalogBulkhead,
            MeterRegistry meterRegistry) {
        this.catalogService = catalogService;
        this.commandService = commandService;
        this.sagaService = sagaService;
        this.relayService = relayService;
        this.enrollmentRepository = enrollmentRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.outboxRepository = outboxRepository;
        this.sagaRepository = sagaRepository;
        this.logRepository = logRepository;
        this.processedReplyRepository = processedReplyRepository;
        this.circuitBreaker = catalogCircuitBreaker;
        this.bulkhead = catalogBulkhead;
        this.meterRegistry = meterRegistry;
    }

    private <T extends Throwable> T findCause(Throwable ex, Class<T> type) {
        Throwable curr = ex;
        while (curr != null) {
            if (type.isInstance(curr)) return type.cast(curr);
            curr = curr.getCause() == curr ? null : curr.getCause();
        }
        return null;
    }

    private ResponseEntity<ErrorResponse> mapCatalogError(Exception ex, String operation) {
        if (findCause(ex, CallNotPermittedException.class) != null) {
            meterRegistry.counter("http.requests.custom", "operation", operation, "result", "circuit_open").increment();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse("CIRCUIT_OPEN", "Circuit breaker is OPEN"));
        }
        if (findCause(ex, BulkheadFullException.class) != null) {
            meterRegistry.counter("http.requests.custom", "operation", operation, "result", "bulkhead_full").increment();
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(new ErrorResponse("BULKHEAD_FULL", "Concurrency limit exceeded"));
        }
        WebClientResponseException resp = findCause(ex, WebClientResponseException.class);
        if (resp != null) {
            int code = resp.getStatusCode().value();
            return ResponseEntity.status(resp.getStatusCode())
                    .body(new ErrorResponse("CATALOG_HTTP_" + code, resp.getMessage()));
        }
        if (findCause(ex, WebClientRequestException.class) != null || findCause(ex, TimeoutException.class) != null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse("CATALOG_UNAVAILABLE", "Catalog unreachable or timed out"));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("CATALOG_UNAVAILABLE", String.valueOf(ex.getMessage())));
    }

    /**
     * Задания 13, 14, 15, 16, 17:
     * - API-Version: 1.0 -> прежняя схема CourseOfferResponse(courseId, title, price) из ЛР №4.
     * - API-Version: 2.0 -> EnrollmentOfferV2Response(+ availableAchievement, achievementAvailable) за <= 1 с.
     * - Без API-Version или с неизвестной версией -> HTTP 400 (отклоняется в JwtAuthFilter / здесь).
     */
    @GetMapping("/enrollment-offers")
    public ResponseEntity<?> getEnrollmentOffer(
            @RequestParam(name = "courseId") Long courseId,
            @RequestParam(name = "delay", defaultValue = "0") long delay,
            @RequestParam(name = "status", defaultValue = "0") int statusOverride,
            @RequestHeader(name = "API-Version", required = false) String apiVersion,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION) String authorization) {

        if (apiVersion == null || (!"1.0".equals(apiVersion) && !"2.0".equals(apiVersion))) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse("INVALID_API_VERSION", "Header API-Version must be 1.0 or 2.0"));
        }

        try {
            if ("1.0".equals(apiVersion)) {
                CourseOfferResponse v1 = catalogService
                        .fetchCourseOfferV1(courseId, delay, statusOverride, apiVersion, authorization)
                        .block();
                meterRegistry.counter("http.requests.custom", "operation", "enrollment_offer_v1", "result", "success").increment();
                return ResponseEntity.ok().header("API-Version", "1.0").body(v1);
            } else {
                EnrollmentOfferV2Response v2 = catalogService
                        .fetchCourseOfferV2(courseId, delay, statusOverride, apiVersion, authorization)
                        .block();
                meterRegistry.counter("http.requests.custom", "operation", "enrollment_offer_v2", "result", "success").increment();
                return ResponseEntity.ok().header("API-Version", "2.0").body(v2);
            }
        } catch (Exception ex) {
            return mapCatalogError(ex, "enrollment_offer");
        }
    }

    @GetMapping("/subscription-offers")
    public ResponseEntity<?> getSubscriptionOffer(
            @RequestParam(name = "courseId") Long courseId,
            @RequestParam(name = "delay", defaultValue = "0") long delay,
            @RequestHeader(name = "API-Version", defaultValue = "1.0") String apiVersion,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION) String authorization) {
        try {
            return ResponseEntity.ok(catalogService.fetchSubscriptionOffer(courseId, delay, apiVersion, authorization).block());
        } catch (Exception ex) {
            return mapCatalogError(ex, "subscription_offer");
        }
    }

    /**
     * Задание 1, 9, 10, 11: Платная запись через Saga-оркестратор.
     * STUDENT создаёт запись ТОЛЬКО для себя; ADMIN — для любого; TEACHER — 403.
     */
    @PostMapping("/enrollments/paid")
    public ResponseEntity<?> createPaidEnrollment(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody PaidEnrollmentSagaService.StartPaidEnrollmentRequest req,
            HttpServletRequest request) {

        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(JwtAuthFilter.PRINCIPAL_ATTR);
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse("UNAUTHORIZED", "Missing JWT"));
        }
        if (req.courseId() == null || req.userId() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", "courseId and userId are required"));
        }

        if (principal.isStudent()) {
            if (!req.userId().equals(principal.userId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                        "code", "FORBIDDEN_STUDENT_OTHER_USER",
                        "message", "STUDENT can create enrollment only for themselves",
                        "jwtUserId", principal.userId(),
                        "requestedUserId", req.userId()
                ));
            }
        } else if (!principal.isAdmin()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", "FORBIDDEN_ROLE",
                    "message", "Role " + principal.role() + " is not allowed to create enrollment"
            ));
        }

        try {
            Map<String, Object> result = sagaService.startPaidEnrollment(idempotencyKey, req);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
        } catch (ResponseStatusException ex) {
            return ResponseEntity.status(ex.getStatusCode())
                    .body(new ErrorResponse(ex.getStatusCode().toString(), ex.getReason()));
        }
    }

    @GetMapping("/sagas/{sagaId}")
    public ResponseEntity<?> getSaga(@PathVariable UUID sagaId, HttpServletRequest request) {
        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(JwtAuthFilter.PRINCIPAL_ATTR);
        SagaInstanceEntity entity = sagaService.findEntity(sagaId);
        if (entity == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("SAGA_NOT_FOUND", "Saga not found"));
        }
        if (principal != null && principal.isStudent() && !entity.getUserId().equals(principal.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("FORBIDDEN_NOT_OWNER", "STUDENT can view only their own Saga"));
        }
        return ResponseEntity.ok(sagaService.getSagaDetails(sagaId));
    }

    /**
     * Преемственность с ЛР №4: бесплатная запись на курс (с защитой JWT и проверкой прав STUDENT).
     */
    @PostMapping("/enrollments")
    public ResponseEntity<?> createEnrollment(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateEnrollmentRequest request,
            HttpServletRequest httpRequest) {
        AuthPrincipal principal = (AuthPrincipal) httpRequest.getAttribute(JwtAuthFilter.PRINCIPAL_ATTR);
        if (principal != null && principal.isStudent() && !request.userId().equals(principal.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("FORBIDDEN_STUDENT_OTHER_USER", "STUDENT can create enrollment only for themselves"));
        }
        if (principal != null && principal.isTeacher()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("FORBIDDEN_ROLE", "TEACHER cannot create student enrollment"));
        }
        try {
            EnrollmentResponse response = commandService.createEnrollment(idempotencyKey, request);
            if (Boolean.TRUE.equals(request.simulateLostResponse())) {
                return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                        .body(new ErrorResponse("LOST_RESPONSE_SIMULATION", "Data committed, response lost"));
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (ResponseStatusException ex) {
            return ResponseEntity.status(ex.getStatusCode())
                    .body(new ErrorResponse(ex.getStatusCode().toString(), ex.getReason()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("TX_ROLLED_BACK", ex.getMessage()));
        }
    }

    @GetMapping("/resilience/status")
    public Map<String, Object> getResilienceStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("circuitBreakerState", circuitBreaker.getState().name());
        status.put("bulkheadMaxConcurrentCalls", bulkhead.getBulkheadConfig().getMaxConcurrentCalls());
        return status;
    }

    @PostMapping("/resilience/reset")
    public Map<String, Object> resetCircuitBreaker() {
        circuitBreaker.reset();
        return getResilienceStatus();
    }

    @PostMapping("/debug/saga-config")
    public Map<String, Object> configureSaga(
            @RequestParam(required = false) Long paymentTimeoutMs,
            @RequestParam(required = false) Integer maxCompensationAttempts) {
        sagaService.configure(paymentTimeoutMs, maxCompensationAttempts);
        return sagaService.configState();
    }

    @PostMapping("/debug/sagas/{sagaId}/replay-command")
    public Map<String, Object> replayCommand(@PathVariable UUID sagaId, @RequestParam String type) {
        return sagaService.replayCommand(sagaId, type);
    }

    @PostMapping("/debug/sagas/{sagaId}/replay-reply")
    public Map<String, Object> replayReply(@PathVariable UUID sagaId, @RequestParam String replyType) {
        return sagaService.replayReply(sagaId, replyType);
    }

    @PostMapping("/debug/reset-db")
    public Map<String, Object> resetDatabase() {
        outboxRepository.deleteAll();
        processedReplyRepository.deleteAll();
        logRepository.deleteAll();
        sagaRepository.deleteAll();
        idempotencyRepository.deleteAll();
        enrollmentRepository.deleteAll();
        circuitBreaker.reset();
        sagaService.configure(2000L, 3);
        relayService.setRelayEnabled(true);
        return getStats();
    }

    @GetMapping("/debug/stats")
    public Map<String, Object> getStats() {
        Map<String, Object> res = new LinkedHashMap<>(sagaService.configState());
        res.put("enrollmentsCount", enrollmentRepository.count());
        res.put("sagasTotal", sagaRepository.count());
        res.put("sagasConfirmed", sagaRepository.countByState(SagaState.CONFIRMED));
        res.put("sagasCancelled", sagaRepository.countByState(SagaState.CANCELLED));
        res.put("sagasManualReview", sagaRepository.countByState(SagaState.MANUAL_REVIEW));
        res.put("sagasDebiting", sagaRepository.countByState(SagaState.DEBITING));
        res.put("sagasCompensating", sagaRepository.countByState(SagaState.COMPENSATING));
        res.put("outboxPending", outboxRepository.countByStatus(OutboxEventEntity.Status.PENDING));
        res.put("outboxPublished", outboxRepository.countByStatus(OutboxEventEntity.Status.PUBLISHED));
        return res;
    }
}
