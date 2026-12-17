package com.edu.catalog.controller;

import com.edu.catalog.domain.CourseEntity;
import com.edu.catalog.dto.CourseOfferResponse;
import com.edu.catalog.dto.CourseSubscriptionPlanDto;
import com.edu.catalog.repository.CourseRepository;
import com.edu.catalog.repository.SeatReservationRepository;
import com.edu.catalog.security.AuthPrincipal;
import com.edu.catalog.security.JwtAuthFilter;
import com.edu.catalog.service.CatalogSagaListener;
import com.edu.catalog.service.CatalogSeedService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@RestController
@RequestMapping("/api")
public class CatalogController {

    private static final Logger log = LoggerFactory.getLogger(CatalogController.class);

    private final CourseRepository courseRepository;
    private final SeatReservationRepository reservationRepository;
    private final CatalogSeedService seedService;
    private final CatalogSagaListener sagaListener;
    private final MeterRegistry meterRegistry;

    private final AtomicInteger requestCounter = new AtomicInteger(0);
    private final AtomicInteger forcedStatus = new AtomicInteger(0);
    private final AtomicInteger failFirstNRequests = new AtomicInteger(0);
    private final AtomicLong forcedDelayMs = new AtomicLong(0);
    private final AtomicReference<String> lastReceivedApiVersion = new AtomicReference<>("");

    public CatalogController(
            CourseRepository courseRepository,
            SeatReservationRepository reservationRepository,
            CatalogSeedService seedService,
            CatalogSagaListener sagaListener,
            MeterRegistry meterRegistry) {
        this.courseRepository = courseRepository;
        this.reservationRepository = reservationRepository;
        this.seedService = seedService;
        this.sagaListener = sagaListener;
        this.meterRegistry = meterRegistry;
    }

    public record UpdateCourseRequest(String title, BigDecimal price, Integer availableSeats) {}
    public record CreateCourseRequest(Long courseId, String title, BigDecimal price, BigDecimal premiumPrice, Integer availableSeats, Long teacherId) {}

    @GetMapping("/courses/{id}/offer")
    public ResponseEntity<?> getOffer(
            @PathVariable Long id,
            @RequestParam(name = "delay", defaultValue = "0") long delayMs,
            @RequestParam(name = "status", defaultValue = "0") int statusOverride,
            @RequestHeader(name = "API-Version", defaultValue = "1.0") String apiVersion) throws InterruptedException {

        lastReceivedApiVersion.set(apiVersion);
        int currentAttempt = requestCounter.incrementAndGet();
        long totalDelay = delayMs > 0 ? delayMs : forcedDelayMs.get();
        if (totalDelay > 0) {
            Thread.sleep(totalDelay);
        }

        if (failFirstNRequests.get() > 0 && currentAttempt <= failFirstNRequests.get()) {
            meterRegistry.counter("http.requests.custom", "operation", "catalog_offer", "result", "error").increment();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .header("X-Catalog-Received-Api-Version", apiVersion)
                    .body(Map.of("code", "SIMULATED_503", "message", "Simulated transient 503"));
        }

        int effectiveStatus = statusOverride > 0 ? statusOverride : forcedStatus.get();
        if (effectiveStatus > 0) {
            meterRegistry.counter("http.requests.custom", "operation", "catalog_offer", "result", "error").increment();
            return ResponseEntity.status(effectiveStatus)
                    .header("X-Catalog-Received-Api-Version", apiVersion)
                    .body(Map.of("code", "CATALOG_FORCED_" + effectiveStatus, "message", "Simulated HTTP " + effectiveStatus));
        }

        CourseEntity course = courseRepository.findById(id).orElse(null);
        if (course == null) {
            meterRegistry.counter("http.requests.custom", "operation", "catalog_offer", "result", "not_found").increment();
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .header("X-Catalog-Received-Api-Version", apiVersion)
                    .body(Map.of("code", "COURSE_NOT_FOUND", "courseId", id));
        }

        meterRegistry.counter("http.requests.custom", "operation", "catalog_offer", "result", "success").increment();
        return ResponseEntity.ok()
                .header("X-Catalog-Received-Api-Version", apiVersion)
                .body(new CourseOfferResponse(course.getCourseId(), course.getTitle(), course.getPrice()));
    }

    @GetMapping("/courses/{id}")
    public ResponseEntity<?> getCourseDetails(
            @PathVariable Long id,
            @RequestHeader(name = "API-Version", defaultValue = "1.0") String apiVersion) {
        lastReceivedApiVersion.set(apiVersion);
        return courseRepository.findById(id)
                .<ResponseEntity<?>>map(c -> {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("courseId", c.getCourseId());
                    body.put("title", c.getTitle());
                    body.put("price", c.getPrice());
                    body.put("availableSeats", c.getAvailableSeats());
                    body.put("teacherId", c.getTeacherId());
                    return ResponseEntity.ok()
                            .header("X-Catalog-Received-Api-Version", apiVersion)
                            .body(body);
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("code", "COURSE_NOT_FOUND", "courseId", id)));
    }

    @GetMapping("/courses/{id}/subscription-plan")
    public ResponseEntity<?> getSubscriptionPlan(
            @PathVariable Long id,
            @RequestParam(name = "delay", defaultValue = "0") long delayMs,
            @RequestHeader(name = "API-Version", defaultValue = "1.0") String apiVersion) throws InterruptedException {
        lastReceivedApiVersion.set(apiVersion);
        if (delayMs > 0) Thread.sleep(delayMs);

        CourseEntity course = courseRepository.findById(id).orElse(null);
        if (course == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("code", "COURSE_NOT_FOUND", "courseId", id));
        }
        return ResponseEntity.ok()
                .header("X-Catalog-Received-Api-Version", apiVersion)
                .body(new CourseSubscriptionPlanDto(
                        course.getCourseId(),
                        course.getTitle(),
                        course.getPrice(),
                        course.getPremiumPrice(),
                        "Includes code reviews, 1-on-1 mentoring, and priority support"
                ));
    }

    @PutMapping("/courses/{courseId}")
    @Transactional
    public ResponseEntity<?> updateCourse(
            @PathVariable Long courseId,
            @RequestBody UpdateCourseRequest req,
            HttpServletRequest request) {

        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(JwtAuthFilter.PRINCIPAL_ATTR);
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("code", "UNAUTHORIZED"));
        }

        CourseEntity course = courseRepository.findById(courseId).orElse(null);
        if (course == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("code", "COURSE_NOT_FOUND"));
        }

        // Задание 10: TEACHER изменяет только свои курсы; ADMIN управляет любыми курсами; STUDENT -> 403.
        if (principal.isAdmin()) {
            // allowed for any course
        } else if (principal.isTeacher()) {
            if (!course.getTeacherId().equals(principal.userId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                        "code", "FORBIDDEN_NOT_COURSE_OWNER",
                        "message", "TEACHER can modify only their own courses",
                        "courseTeacherId", course.getTeacherId(),
                        "callerUserId", principal.userId()
                ));
            }
        } else {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", "FORBIDDEN_ROLE",
                    "message", "Role " + principal.role() + " cannot modify courses"
            ));
        }

        if (req.title() != null && !req.title().isBlank()) course.setTitle(req.title());
        if (req.price() != null) course.setPrice(req.price());
        if (req.availableSeats() != null) course.setAvailableSeats(req.availableSeats());
        courseRepository.save(course);

        return ResponseEntity.ok(Map.of(
                "courseId", course.getCourseId(),
                "title", course.getTitle(),
                "price", course.getPrice(),
                "availableSeats", course.getAvailableSeats(),
                "teacherId", course.getTeacherId(),
                "updatedBy", principal.userId(),
                "updatedByRole", principal.role()
        ));
    }

    @PostMapping("/courses")
    @Transactional
    public ResponseEntity<?> createCourse(@RequestBody CreateCourseRequest req, HttpServletRequest request) {
        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(JwtAuthFilter.PRINCIPAL_ATTR);
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("code", "UNAUTHORIZED"));
        }
        if (!principal.isAdmin()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", "FORBIDDEN_ADMIN_ONLY",
                    "message", "Only ADMIN can create arbitrary courses"
            ));
        }
        CourseEntity saved = courseRepository.save(new CourseEntity(
                req.courseId(),
                req.title(),
                req.price() != null ? req.price() : new BigDecimal("10000.00"),
                req.premiumPrice() != null ? req.premiumPrice() : new BigDecimal("1990.00"),
                req.availableSeats() != null ? req.availableSeats() : 10,
                req.teacherId() != null ? req.teacherId() : 201L
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PostMapping("/simulation/config")
    public Map<String, Object> configureSimulation(
            @RequestParam(name = "forcedStatus", defaultValue = "0") int status,
            @RequestParam(name = "failFirstN", defaultValue = "0") int failFirstN,
            @RequestParam(name = "forcedDelayMs", defaultValue = "0") long delayMs,
            @RequestParam(name = "resetCounter", defaultValue = "true") boolean resetCounter) {
        this.forcedStatus.set(status);
        this.failFirstNRequests.set(failFirstN);
        this.forcedDelayMs.set(delayMs);
        if (resetCounter) {
            this.requestCounter.set(0);
        }
        log.info("Catalog simulation updated: forcedStatus={}, failFirstN={}, forcedDelayMs={}", status, failFirstN, delayMs);
        return getSimulationStats();
    }

    @GetMapping("/simulation/stats")
    public Map<String, Object> getSimulationStats() {
        return Map.of(
                "requestCount", this.requestCounter.get(),
                "forcedStatus", this.forcedStatus.get(),
                "failFirstNRequests", this.failFirstNRequests.get(),
                "forcedDelayMs", this.forcedDelayMs.get(),
                "lastReceivedApiVersion", this.lastReceivedApiVersion.get()
        );
    }

    @PostMapping("/debug/config")
    public Map<String, Object> configureDebug(
            @RequestParam(required = false) Integer forcedStatus,
            @RequestParam(required = false) Long forcedDelayMs) {
        if (forcedStatus != null) this.forcedStatus.set(forcedStatus);
        if (forcedDelayMs != null) this.forcedDelayMs.set(forcedDelayMs);
        return getDebugStats();
    }

    @PostMapping("/debug/reset-db")
    public Map<String, Object> resetDb() {
        forcedStatus.set(0);
        failFirstNRequests.set(0);
        forcedDelayMs.set(0);
        requestCounter.set(0);
        lastReceivedApiVersion.set("");
        sagaListener.resetCounters();
        seedService.resetAll();
        return getDebugStats();
    }

    @GetMapping("/debug/stats")
    public Map<String, Object> getDebugStats() {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("forcedStatus", forcedStatus.get());
        res.put("forcedDelayMs", forcedDelayMs.get());
        res.put("requestCount", requestCounter.get());
        res.put("lastReceivedApiVersion", lastReceivedApiVersion.get());
        res.put("courses", courseRepository.findAll());
        res.put("reservationsReserved", reservationRepository.countByStatus("RESERVED"));
        res.put("reservationsReleased", reservationRepository.countByStatus("RELEASED"));
        res.put("reservationsFailed", reservationRepository.countByStatus("FAILED"));
        res.putAll(sagaListener.counters());
        return res;
    }
}
