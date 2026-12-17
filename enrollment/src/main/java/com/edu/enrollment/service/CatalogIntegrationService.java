package com.edu.enrollment.service;

import com.edu.enrollment.client.CatalogHttpClient;
import com.edu.enrollment.client.AchievementHttpClient;
import com.edu.enrollment.config.CatalogClientConfig;
import com.edu.enrollment.dto.CourseOfferResponse;
import com.edu.enrollment.dto.EnrollmentOfferV2Response;
import com.edu.enrollment.dto.AchievementOfferResponse;
import com.edu.enrollment.dto.SubscriptionOfferResponse;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.reactor.bulkhead.operator.BulkheadOperator;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.Optional;

@Service
public class CatalogIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(CatalogIntegrationService.class);

    private final CatalogHttpClient catalogHttpClient;
    private final AchievementHttpClient achievementHttpClient;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;

    public CatalogIntegrationService(
            CatalogHttpClient catalogHttpClient,
            AchievementHttpClient achievementHttpClient,
            CircuitBreaker catalogCircuitBreaker,
            Bulkhead catalogBulkhead) {
        this.catalogHttpClient = catalogHttpClient;
        this.achievementHttpClient = achievementHttpClient;
        this.circuitBreaker = catalogCircuitBreaker;
        this.bulkhead = catalogBulkhead;
    }

    private Retry buildRetrySpec(String opName, Long courseId) {
        return Retry.backoff(2, Duration.ofMillis(100))
                .maxBackoff(Duration.ofMillis(250))
                .jitter(0.0)
                .filter(CatalogClientConfig::isServerOrNetworkFailure)
                .doBeforeRetry(signal -> log.warn("Retrying {} (attempt #{}) for courseId={} due to: {}",
                        opName, signal.totalRetries() + 2, courseId, signal.failure().getMessage()));
    }

    public Mono<CourseOfferResponse> fetchCourseOfferV1(
            Long courseId, long delayMs, int statusOverride, String apiVersion, String authorization) {
        return Mono.defer(() -> catalogHttpClient.getCourseOffer(courseId, delayMs, statusOverride, apiVersion, authorization))
                .retryWhen(buildRetrySpec("catalog_offer", courseId))
                .timeout(Duration.ofMillis(900))
                .transformDeferred(BulkheadOperator.of(bulkhead))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker));
    }

    /** Задания 13–16 (Вариант 1): параллельно запрашивает курс и достижение за <= 1 с. */
    public Mono<EnrollmentOfferV2Response> fetchCourseOfferV2(
            Long courseId, long delayMs, int statusOverride, String apiVersion, String authorization) {

        Mono<CourseOfferResponse> courseMono = Mono.defer(() ->
                        catalogHttpClient.getCourseOffer(courseId, delayMs, statusOverride, apiVersion, authorization))
                .retryWhen(buildRetrySpec("catalog_offer_v2", courseId))
                .timeout(Duration.ofMillis(850))
                .transformDeferred(BulkheadOperator.of(bulkhead))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker));

        Mono<Optional<AchievementOfferResponse>> achMono = Mono.defer(() ->
                        achievementHttpClient.getAchievementOffer(courseId, apiVersion, authorization))
                .timeout(Duration.ofMillis(600))
                .map(Optional::of)
                .onErrorResume(ex -> {
                    log.warn("Optional Variant 1 achievement source unavailable for courseId={}: {}",
                            courseId, ex.getMessage());
                    return Mono.just(Optional.empty());
                });

        return Mono.zip(courseMono, achMono)
                .timeout(Duration.ofMillis(950))
                .map(tuple -> {
                    CourseOfferResponse c = tuple.getT1();
                    Optional<AchievementOfferResponse> a = tuple.getT2();
                    return new EnrollmentOfferV2Response(
                            c.courseId(), c.title(), c.price(),
                            a.orElse(null), a.isPresent());
                });
    }

    public Mono<SubscriptionOfferResponse> fetchSubscriptionOffer(
            Long courseId, long delayMs, String apiVersion, String authorization) {
        return Mono.defer(() -> catalogHttpClient.getSubscriptionPlan(courseId, delayMs, apiVersion, authorization))
                .retryWhen(buildRetrySpec("subscription_offer", courseId))
                .timeout(Duration.ofMillis(900))
                .transformDeferred(BulkheadOperator.of(bulkhead))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker));
    }
}
