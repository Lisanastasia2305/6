#!/usr/bin/env python3
"""
Конвертер проекта ЛР5: Вариант 3 (Подписки) -> Вариант 1 (Достижения).

Использование (в одной директории с generate_laba5.py от одногруппника):

    python3 generate_laba5_variant1.py

Скрипт:
1. Импортирует FILES из generate_laba5.py (базовая V3-структура).
2. Удаляет subscription-service.
3. Делает глобальные текстовые замены (subscription -> achievement, tariff -> achievement).
4. Полностью перезаписывает файлы, где замены недостаточно (enrollment/config, dto, client,
   controller, service, Docker Compose, api-gateway routes).
5. Пересоздаёт achievement-service с нуля.
6. Обновляет postman.json, test_all_lab5.sh, run.md под Вариант 1.
7. Записывает итоговую структуру в текущую директорию.
"""

from pathlib import Path
import re
import sys

try:
    from generate_laba5 import FILES as V3_FILES
except ImportError:
    print("ОШИБКА: рядом должен лежать generate_laba5.py (V3) от одногруппника.")
    sys.exit(1)

# ============================================================
# 1. ГЛОБАЛЬНЫЕ ЗАМЕНЫ (применяются ко всем файлам, кроме полностью перезаписанных)
# ============================================================
TEXT_REPLACES = [
    # Инфраструктура
    ("subscription-service", "achievement-service"),
    ("subscription-postgres", "achievement-postgres"),
    ("edu_subscription_pg_lab5", "edu_achievement_pg_lab5"),
    ("subscription_service_lab5", "achievement_service_lab5"),
    ("subscription_db", "achievement_db"),
    ("pgdata_subscription_lab5", "pgdata_achievement_lab5"),
    ("SUBSCRIPTION_SERVICE_URL", "ACHIEVEMENT_SERVICE_URL"),
    ("SUBSCRIPTION_URL", "ACHIEVEMENT_URL"),
    # Java пакеты/классы
    ("com.edu.subscription", "com.edu.achievement"),
    ("SubscriptionApplication", "AchievementApplication"),
    ("SubscriptionServiceProperties", "AchievementServiceProperties"),
    ("SubscriptionHttpClient", "AchievementHttpClient"),
    ("SubscriptionHandlerService", "AchievementHandlerService"),
    ("SubscriptionRepository", "AchievementRepository"),
    ("SubscriptionEntity", "AchievementEntity"),
    ("SubscriptionController", "AchievementController"),
    ("SubscriptionResponse", "AchievementResponse"),
    ("TariffOfferResponse", "AchievementOfferResponse"),
    ("TariffOffer", "AchievementOffer"),
    # Поля V2
    ("tariffOffer", "availableAchievement"),
    ("subscriptionAvailable", "achievementAvailable"),
    # YAML
    ("services.subscription", "services.achievement"),
    ("subscription:\n    url:", "achievement:\n    url:"),
    ("subscription-url", "achievement-url"),
    # Событийные имена
    ("ACTIVATED_ON_CONFIRMED", "ISSUED_ON_CONFIRMED"),
    ("activatedOnConfirmedCount", "issuedOnConfirmedCount"),
    ("subscription-confirmed-handler", "achievement-confirmed-handler"),
    # Только там, где однозначно
    ("/api/subscriptions", "/api/achievements"),
    ("subscription-route", "achievement-route"),
    ("SUBSCRIPTION_FORCED_ERROR", "ACHIEVEMENT_FORCED_ERROR"),
]

# ============================================================
# 2. ФАЙЛЫ, КОТОРЫЕ НЕ ПОДЛЕЖАТ КОНВЕРТАЦИИ — УДАЛЯЕМ
# ============================================================
DELETE_PREFIXES = [
    "subscription-service/",
]

# ============================================================
# 3. ПОЛНОСТЬЮ ПЕРЕЗАПИСЫВАЕМЫЕ ФАЙЛЫ
# (заменяют одноимённые после конвертации)
# ============================================================
OVERRIDES = {}

# ---------- docker-compose.yml ----------
OVERRIDES["docker-compose.yml"] = '''services:
  enrollment-postgres:
    image: postgres:16-alpine
    container_name: edu_enrollment_pg_lab5
    environment:
      POSTGRES_DB: enrollment_db
      POSTGRES_USER: ${DB_USER:-postgres}
      POSTGRES_PASSWORD: ${DB_PASSWORD:-postgres}
    ports: ["5434:5432"]
    volumes: [pgdata_enrollment_lab5:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d enrollment_db"]
      interval: 3s
      timeout: 3s
      retries: 15

  achievement-postgres:
    image: postgres:16-alpine
    container_name: edu_achievement_pg_lab5
    environment:
      POSTGRES_DB: achievement_db
      POSTGRES_USER: ${DB_USER:-postgres}
      POSTGRES_PASSWORD: ${DB_PASSWORD:-postgres}
    ports: ["5435:5432"]
    volumes: [pgdata_achievement_lab5:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d achievement_db"]
      interval: 3s
      timeout: 3s
      retries: 15

  catalog-postgres:
    image: postgres:16-alpine
    container_name: edu_catalog_pg_lab5
    environment:
      POSTGRES_DB: catalog_db
      POSTGRES_USER: ${DB_USER:-postgres}
      POSTGRES_PASSWORD: ${DB_PASSWORD:-postgres}
    ports: ["5436:5432"]
    volumes: [pgdata_catalog_lab5:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d catalog_db"]
      interval: 3s
      timeout: 3s
      retries: 15

  payment-postgres:
    image: postgres:16-alpine
    container_name: edu_payment_pg_lab5
    environment:
      POSTGRES_DB: payment_db
      POSTGRES_USER: ${DB_USER:-postgres}
      POSTGRES_PASSWORD: ${DB_PASSWORD:-postgres}
    ports: ["5437:5432"]
    volumes: [pgdata_payment_lab5:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d payment_db"]
      interval: 3s
      timeout: 3s
      retries: 15

  rabbitmq:
    image: rabbitmq:3.13-management-alpine
    container_name: edu_rabbitmq_lab5
    ports: ["5672:5672", "15672:15672"]
    volumes: [rabbitmq_data_lab5:/var/lib/rabbitmq]
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "-q", "ping"]
      interval: 5s
      timeout: 5s
      retries: 15

  catalog:
    build: {context: ./catalog, network: host}
    container_name: catalog_service_lab5
    ports: ["8081:8081"]
    environment:
      SERVER_PORT: 8081
      SPRING_DATASOURCE_URL: jdbc:postgresql://catalog-postgres:5432/catalog_db
      SPRING_DATASOURCE_USERNAME: ${DB_USER:-postgres}
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-postgres}
      SPRING_RABBITMQ_HOST: rabbitmq
    depends_on:
      catalog-postgres: {condition: service_healthy}
      rabbitmq: {condition: service_healthy}

  payment-service:
    build: {context: ./payment-service, network: host}
    container_name: payment_service_lab5
    ports: ["8085:8085"]
    environment:
      SERVER_PORT: 8085
      SPRING_DATASOURCE_URL: jdbc:postgresql://payment-postgres:5432/payment_db
      SPRING_DATASOURCE_USERNAME: ${DB_USER:-postgres}
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-postgres}
      SPRING_RABBITMQ_HOST: rabbitmq
    depends_on:
      payment-postgres: {condition: service_healthy}
      rabbitmq: {condition: service_healthy}

  achievement-service:
    build: {context: ./achievement-service, network: host}
    container_name: achievement_service_lab5
    ports: ["8083:8083"]
    environment:
      SERVER_PORT: 8083
      SPRING_DATASOURCE_URL: jdbc:postgresql://achievement-postgres:5432/achievement_db
      SPRING_DATASOURCE_USERNAME: ${DB_USER:-postgres}
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-postgres}
      SPRING_RABBITMQ_HOST: rabbitmq
    depends_on:
      achievement-postgres: {condition: service_healthy}
      rabbitmq: {condition: service_healthy}

  enrollment:
    build: {context: ./enrollment, network: host}
    container_name: enrollment_service_lab5
    ports: ["8082:8082"]
    environment:
      SERVER_PORT: 8082
      CATALOG_SERVICE_URL: ${CATALOG_SERVICE_URL:-http://catalog:8081}
      ACHIEVEMENT_SERVICE_URL: ${ACHIEVEMENT_SERVICE_URL:-http://achievement-service:8083}
      SPRING_DATASOURCE_URL: jdbc:postgresql://enrollment-postgres:5432/enrollment_db
      SPRING_DATASOURCE_USERNAME: ${DB_USER:-postgres}
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-postgres}
      SPRING_RABBITMQ_HOST: rabbitmq
      RELAY_INSTANCE_ID: relay-1
      RELAY_ENABLED: "true"
    depends_on:
      enrollment-postgres: {condition: service_healthy}
      rabbitmq: {condition: service_healthy}
      catalog: {condition: service_started}
      payment-service: {condition: service_started}
      achievement-service: {condition: service_started}

  api-gateway:
    build: {context: ./api-gateway, network: host}
    container_name: api_gateway_lab5
    ports: ["8080:8080"]
    environment:
      SERVER_PORT: 8080
      CATALOG_SERVICE_URL: http://catalog:8081
      ENROLLMENT_SERVICE_URL: http://enrollment:8082
      ACHIEVEMENT_SERVICE_URL: http://achievement-service:8083
      PAYMENT_SERVICE_URL: http://payment-service:8085
    depends_on:
      catalog: {condition: service_started}
      enrollment: {condition: service_started}
      achievement-service: {condition: service_started}
      payment-service: {condition: service_started}

volumes:
  pgdata_enrollment_lab5:
  pgdata_achievement_lab5:
  pgdata_catalog_lab5:
  pgdata_payment_lab5:
  rabbitmq_data_lab5:
'''

# ---------- api-gateway routes ----------
OVERRIDES["api-gateway/src/main/resources/application.yml"] = '''server:
  port: ${SERVER_PORT:8080}
  shutdown: graceful

spring:
  application:
    name: api-gateway
  lifecycle:
    timeout-per-shutdown-phase: 15s
  cloud:
    gateway:
      default-filters:
        - AddResponseHeader=X-Via-Gateway, true
      routes:
        - id: catalog-route
          uri: ${CATALOG_SERVICE_URL:http://localhost:8081}
          predicates:
            - Path=/api/courses/**
        - id: enrollment-route
          uri: ${ENROLLMENT_SERVICE_URL:http://localhost:8082}
          predicates:
            - Path=/api/enrollments/**,/api/enrollment-offers/**,/api/sagas/**
        - id: achievement-route
          uri: ${ACHIEVEMENT_SERVICE_URL:http://localhost:8083}
          predicates:
            - Path=/api/achievements/**
        - id: payment-route
          uri: ${PAYMENT_SERVICE_URL:http://localhost:8085}
          predicates:
            - Path=/api/payments/**

jwt:
  secret: ${JWT_SECRET:edu-platform-lab5-super-secret-jwt-key-2026-hs256}
  issuer: ${JWT_ISSUER:edu-platform-auth}
  audience: ${JWT_AUDIENCE:edu-platform-api}

management:
  endpoints:
    web:
      exposure:
        include: health,info,gateway
  endpoint:
    health:
      probes:
        enabled: true
      show-details: always
'''

# ---------- enrollment/application.yml (services.achievement) ----------
OVERRIDES["enrollment/src/main/resources/application.yml"] = '''server:
  port: ${SERVER_PORT:8082}
  shutdown: graceful

spring:
  application:
    name: enrollment-service
  lifecycle:
    timeout-per-shutdown-phase: 15s
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5434/enrollment_db}
    username: ${SPRING_DATASOURCE_USERNAME:postgres}
    password: ${SPRING_DATASOURCE_PASSWORD:postgres}
  jpa:
    hibernate:
      ddl-auto: update
    open-in-view: false
  rabbitmq:
    host: ${SPRING_RABBITMQ_HOST:localhost}
    port: ${SPRING_RABBITMQ_PORT:5672}
    username: ${SPRING_RABBITMQ_USERNAME:guest}
    password: ${SPRING_RABBITMQ_PASSWORD:guest}
    publisher-confirm-type: correlated
    publisher-returns: true
    template:
      mandatory: true
    listener:
      simple:
        acknowledge-mode: manual
        prefetch: 1

services:
  catalog:
    url: ${CATALOG_SERVICE_URL:http://localhost:8081}
  achievement:
    url: ${ACHIEVEMENT_SERVICE_URL:http://localhost:8083}

relay:
  instance-id: ${RELAY_INSTANCE_ID:relay-1}
  enabled: ${RELAY_ENABLED:true}
  lease-seconds: 5

saga:
  payment-timeout-ms: ${SAGA_PAYMENT_TIMEOUT_MS:2000}
  max-compensation-attempts: ${SAGA_MAX_COMPENSATION_ATTEMPTS:3}

jwt:
  secret: ${JWT_SECRET:edu-platform-lab5-super-secret-jwt-key-2026-hs256}
  issuer: ${JWT_ISSUER:edu-platform-auth}
  audience: ${JWT_AUDIENCE:edu-platform-api}

management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus,metrics
  endpoint:
    health:
      probes:
        enabled: true
      show-details: always
'''

# ---------- enrollment: SubscriptionServiceProperties -> AchievementServiceProperties ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/config/AchievementServiceProperties.java"] = '''package com.edu.enrollment.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "services.achievement")
@Validated
public class AchievementServiceProperties {

    @NotBlank(message = "ACHIEVEMENT_SERVICE_URL обязателен")
    @Pattern(regexp = "^https?://.+", message = "ACHIEVEMENT_SERVICE_URL должен быть корректным HTTP/HTTPS URL")
    private String url;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
'''

# ---------- enrollment: AchievementHttpClient ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/client/AchievementHttpClient.java"] = '''package com.edu.enrollment.client;

import com.edu.enrollment.dto.AchievementOfferResponse;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import reactor.core.publisher.Mono;

@HttpExchange("/api/achievements")
public interface AchievementHttpClient {

    @GetExchange("/offer")
    Mono<AchievementOfferResponse> getAchievementOffer(
            @RequestParam("courseId") Long courseId,
            @RequestHeader("API-Version") String apiVersion,
            @RequestHeader("Authorization") String authorization);
}
'''

# ---------- enrollment: AchievementOfferResponse ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/dto/AchievementOfferResponse.java"] = '''package com.edu.enrollment.dto;

public record AchievementOfferResponse(
        Long courseId,
        String achievementCode,
        String achievementTitle,
        String description
) {}
'''

# ---------- enrollment: EnrollmentOfferV2Response ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/dto/EnrollmentOfferV2Response.java"] = '''package com.edu.enrollment.dto;

import java.math.BigDecimal;

/**
 * Ответ API 2.0 (Вариант 1 — Достижения):
 * сохраняет поля курса из API 1.0 и добавляет availableAchievement и achievementAvailable.
 */
public record EnrollmentOfferV2Response(
        Long courseId,
        String title,
        BigDecimal price,
        AchievementOfferResponse availableAchievement,
        boolean achievementAvailable
) {}
'''

# ---------- enrollment: CatalogClientConfig ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/config/CatalogClientConfig.java"] = '''package com.edu.enrollment.config;

import com.edu.enrollment.client.CatalogHttpClient;
import com.edu.enrollment.client.AchievementHttpClient;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.netty.channel.ChannelOption;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.reactive.function.client.support.WebClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import reactor.netty.http.client.HttpClient;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

@Configuration
@EnableConfigurationProperties({CatalogServiceProperties.class, AchievementServiceProperties.class})
public class CatalogClientConfig {

    @Bean
    public CatalogHttpClient catalogHttpClient(CatalogServiceProperties props) {
        return createCatalogHttpClient(props.getUrl());
    }

    public CatalogHttpClient createCatalogHttpClient(String baseUrl) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 250)
                .responseTimeout(Duration.ofMillis(450));
        WebClient webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
        return HttpServiceProxyFactory.builderFor(WebClientAdapter.create(webClient))
                .build()
                .createClient(CatalogHttpClient.class);
    }

    @Bean
    public AchievementHttpClient achievementHttpClient(AchievementServiceProperties props) {
        return createAchievementHttpClient(props.getUrl());
    }

    public AchievementHttpClient createAchievementHttpClient(String baseUrl) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 250)
                .responseTimeout(Duration.ofMillis(550));
        WebClient webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
        return HttpServiceProxyFactory.builderFor(WebClientAdapter.create(webClient))
                .build()
                .createClient(AchievementHttpClient.class);
    }

    @Bean
    public CircuitBreaker catalogCircuitBreaker() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(4)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(2)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordException(CatalogClientConfig::isServerOrNetworkFailure)
                .build();
        return CircuitBreaker.of("catalog", config);
    }

    @Bean
    public Bulkhead catalogBulkhead() {
        BulkheadConfig config = BulkheadConfig.custom()
                .maxConcurrentCalls(5)
                .maxWaitDuration(Duration.ZERO)
                .build();
        return Bulkhead.of("catalog", config);
    }

    public static boolean isServerOrNetworkFailure(Throwable ex) {
        if (ex == null) return false;
        if (ex instanceof WebClientRequestException || ex instanceof IOException || ex instanceof TimeoutException) {
            return true;
        }
        if (ex instanceof WebClientResponseException resp) {
            return resp.getStatusCode().value() == 503;
        }
        return ex.getCause() != null && ex.getCause() != ex && isServerOrNetworkFailure(ex.getCause());
    }
}
'''

# ---------- enrollment: CatalogIntegrationService (fetchCourseOfferV2 -> achievement) ----------
OVERRIDES["enrollment/src/main/java/com/edu/enrollment/service/CatalogIntegrationService.java"] = '''package com.edu.enrollment.service;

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
'''

# ---------- enrollment: тесты (переименование ссылок) ----------
OVERRIDES["enrollment/src/test/java/com/edu/enrollment/EnrollmentLab5Tests.java"] = '''package com.edu.enrollment;

import com.edu.enrollment.client.AchievementHttpClient;
import com.edu.enrollment.client.CatalogHttpClient;
import com.edu.enrollment.config.CatalogClientConfig;
import com.edu.enrollment.dto.AchievementOfferResponse;
import com.edu.enrollment.dto.CourseOfferResponse;
import com.edu.enrollment.dto.EnrollmentOfferV2Response;
import com.edu.enrollment.security.AuthPrincipal;
import com.edu.enrollment.security.JwtService;
import com.edu.enrollment.service.CatalogIntegrationService;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

class EnrollmentLab5Tests {

    private MockWebServer mockCatalog;
    private MockWebServer mockAchievement;
    private CatalogIntegrationService integrationService;

    @BeforeEach
    void setUp() throws IOException {
        mockCatalog = new MockWebServer(); mockCatalog.start();
        mockAchievement = new MockWebServer(); mockAchievement.start();
        CatalogClientConfig config = new CatalogClientConfig();
        CatalogHttpClient catalogClient = config.createCatalogHttpClient(mockCatalog.url("/").toString());
        AchievementHttpClient achClient = config.createAchievementHttpClient(mockAchievement.url("/").toString());
        CircuitBreaker cb = config.catalogCircuitBreaker();
        Bulkhead bh = config.catalogBulkhead();
        integrationService = new CatalogIntegrationService(catalogClient, achClient, cb, bh);
    }

    @AfterEach
    void tearDown() throws IOException { mockCatalog.shutdown(); mockAchievement.shutdown(); }

    @Test
    @DisplayName("API 1.0 через @HttpExchange пробрасывает API-Version, сохраняет схему ЛР4")
    void testApiV1() throws Exception {
        mockCatalog.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\\"courseId\\":1,\\"title\\":\\"Spring Boot Microservices\\",\\"price\\":12000.00}"));
        CourseOfferResponse r = integrationService.fetchCourseOfferV1(1L, 0, 0, "1.0", "Bearer x").block();
        Assertions.assertNotNull(r);
        Assertions.assertEquals("Spring Boot Microservices", r.title());
        RecordedRequest req = mockCatalog.takeRequest();
        Assertions.assertEquals("1.0", req.getHeader("API-Version"));
    }

    @Test
    @DisplayName("API 2.0 (Вариант 1): курс + availableAchievement + achievementAvailable, деградация achievement")
    void testApiV2() {
        mockCatalog.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\\"courseId\\":1,\\"title\\":\\"SBM\\",\\"price\\":12000.00}"));
        mockAchievement.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\\"courseId\\":1,\\"achievementCode\\":\\"COURSE_COMPLETED_1\\","
                        + "\\"achievementTitle\\":\\"Course completion achievement\\",\\"description\\":\\"Awarded\\"}"));

        long t0 = System.currentTimeMillis();
        EnrollmentOfferV2Response ok = integrationService.fetchCourseOfferV2(1L, 0, 0, "2.0", "Bearer x").block();
        Assertions.assertTrue(System.currentTimeMillis() - t0 < 1000);
        Assertions.assertTrue(ok.achievementAvailable());
        Assertions.assertEquals("COURSE_COMPLETED_1", ok.availableAchievement().achievementCode());

        // Отказ achievement -> 200 OK + achievementAvailable=false
        mockCatalog.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\\"courseId\\":1,\\"title\\":\\"SBM\\",\\"price\\":12000.00}"));
        mockAchievement.enqueue(new MockResponse().setResponseCode(503));

        EnrollmentOfferV2Response degraded = integrationService.fetchCourseOfferV2(1L, 0, 0, "2.0", "Bearer x").block();
        Assertions.assertNotNull(degraded);
        Assertions.assertFalse(degraded.achievementAvailable());
        Assertions.assertNull(degraded.availableAchievement());
    }

    @Test
    @DisplayName("JWT: подпись, exp, iss, aud")
    void testJwt() {
        String secret = "edu-platform-lab5-super-secret-jwt-key-2026-hs256";
        JwtService jwt = new JwtService(secret, "edu-platform-auth", "edu-platform-api");
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        String valid = Jwts.builder().subject("101").issuer("edu-platform-auth")
                .audience().add("edu-platform-api").and()
                .claim("userId", 101L).claim("role", "STUDENT")
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(key, Jwts.SIG.HS256).compact();
        AuthPrincipal p = jwt.validateAndParse(valid);
        Assertions.assertTrue(p.isStudent());

        String expired = Jwts.builder().subject("101").issuer("edu-platform-auth")
                .audience().add("edu-platform-api").and()
                .claim("userId", 101L).claim("role", "STUDENT")
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256).compact();
        Assertions.assertThrows(Exception.class, () -> jwt.validateAndParse(expired));
    }
}
'''

# ---------- achievement-service (ВСЁ С НУЛЯ) ----------
ACH = "achievement-service"

OVERRIDES[f"{ACH}/Dockerfile"] = V3_FILES["subscription-service/Dockerfile"]

OVERRIDES[f"{ACH}/pom.xml"] = '''<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.2.5</version>
        <relativePath/>
    </parent>
    <groupId>com.edu</groupId>
    <artifactId>achievement-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <properties><java.version>17</java.version></properties>
    <dependencies>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
        <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
        <dependency><groupId>io.micrometer</groupId><artifactId>micrometer-registry-prometheus</artifactId></dependency>
        <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>0.12.5</version></dependency>
        <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-impl</artifactId><version>0.12.5</version><scope>runtime</scope></dependency>
        <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-jackson</artifactId><version>0.12.5</version><scope>runtime</scope></dependency>
        <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
    </dependencies>
    <build><plugins><plugin><groupId>org.springframework.boot</groupId><artifactId>spring-boot-maven-plugin</artifactId></plugin></plugins></build>
</project>
'''

OVERRIDES[f"{ACH}/src/main/resources/application.yml"] = '''server:
  port: ${SERVER_PORT:8083}
  shutdown: graceful

spring:
  application:
    name: achievement-service
  lifecycle:
    timeout-per-shutdown-phase: 15s
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5435/achievement_db}
    username: ${SPRING_DATASOURCE_USERNAME:postgres}
    password: ${SPRING_DATASOURCE_PASSWORD:postgres}
  jpa:
    hibernate:
      ddl-auto: update
    open-in-view: false
  rabbitmq:
    host: ${SPRING_RABBITMQ_HOST:localhost}
    port: ${SPRING_RABBITMQ_PORT:5672}
    username: ${SPRING_RABBITMQ_USERNAME:guest}
    password: ${SPRING_RABBITMQ_PASSWORD:guest}
    listener:
      simple:
        acknowledge-mode: manual
        prefetch: 1

jwt:
  secret: ${JWT_SECRET:edu-platform-lab5-super-secret-jwt-key-2026-hs256}
  issuer: ${JWT_ISSUER:edu-platform-auth}
  audience: ${JWT_AUDIENCE:edu-platform-api}

management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus,metrics
  endpoint:
    health:
      probes:
        enabled: true
      show-details: always
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/AchievementApplication.java"] = '''package com.edu.achievement;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AchievementApplication {
    public static void main(String[] args) { SpringApplication.run(AchievementApplication.class, args); }
}
'''

# --- Security: как у subscription-service, но с package com.edu.achievement ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/security/AuthPrincipal.java"] = '''package com.edu.achievement.security;

public record AuthPrincipal(Long userId, String role) {
    public boolean isAdmin() { return "ADMIN".equalsIgnoreCase(role); }
    public boolean isTeacher() { return "TEACHER".equalsIgnoreCase(role); }
    public boolean isStudent() { return "STUDENT".equalsIgnoreCase(role); }
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/security/JwtService.java"] = '''package com.edu.achievement.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

@Service
public class JwtService {
    private final SecretKey secretKey;
    private final String expectedIssuer, expectedAudience;

    public JwtService(@Value("${jwt.secret}") String secret,
                      @Value("${jwt.issuer}") String iss,
                      @Value("${jwt.audience}") String aud) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expectedIssuer = iss;
        this.expectedAudience = aud;
    }

    public AuthPrincipal validateAndParse(String token) {
        Claims c = Jwts.parser().verifyWith(secretKey)
                .requireIssuer(expectedIssuer).requireAudience(expectedAudience)
                .build().parseSignedClaims(token).getPayload();
        Number n = c.get("userId", Number.class);
        Long uid = n != null ? n.longValue() : Long.parseLong(c.getSubject());
        String role = c.get("role", String.class);
        if (role == null || role.isBlank()) throw new IllegalArgumentException("Missing role");
        return new AuthPrincipal(uid, role.toUpperCase());
    }
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/security/JwtAuthFilter.java"] = '''package com.edu.achievement.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    public static final String PRINCIPAL_ATTR = "AUTH_PRINCIPAL";
    private static final List<String> REQUIRED_VERSION_PREFIXES = List.of();
    private final JwtService jwtService;
    private final ObjectMapper om;

    public JwtAuthFilter(JwtService j, ObjectMapper o) { this.jwtService = j; this.om = o; }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest r) {
        String p = r.getRequestURI();
        return p.startsWith("/api/debug") || p.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String h = req.getHeader("Authorization");
        if (h == null || !h.startsWith("Bearer ")) {
            err(res, 401, "Missing Bearer"); return;
        }
        try {
            req.setAttribute(PRINCIPAL_ATTR, jwtService.validateAndParse(h.substring(7).trim()));
        } catch (Exception ex) {
            err(res, 401, "JWT invalid: " + ex.getMessage()); return;
        }
        String v = req.getHeader("API-Version");
        if (v != null && !v.isBlank() && !"1.0".equals(v) && !"2.0".equals(v)) {
            err(res, 400, "Unsupported API-Version: " + v); return;
        }
        chain.doFilter(req, res);
    }

    private void err(HttpServletResponse r, int s, String m) throws IOException {
        r.setStatus(s); r.setContentType(MediaType.APPLICATION_JSON_VALUE);
        om.writeValue(r.getWriter(), Map.of("code", "ERROR", "message", m));
    }
}
'''

# --- RabbitTopology ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/config/RabbitTopologyConfig.java"] = '''package com.edu.achievement.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitTopologyConfig {
    public static final String EXCHANGE_NAME = "edu.events.exchange";
    public static final String ROUTING_KEY = "enrollment.created";
    public static final String QUEUE_NAME = "enrollment.created.queue";
    public static final String DLX_EXCHANGE_NAME = "edu.dlx.exchange";
    public static final String DLQ_ROUTING_KEY = "enrollment.dlq";
    public static final String DLQ_QUEUE_NAME = "enrollment.created.dlq";

    public static final String SAGA_EXCHANGE = "edu.saga.exchange";
    public static final String CONFIRMED_ROUTING_KEY = "enrollment.confirmed";
    public static final String CONFIRMED_QUEUE = "enrollment.confirmed.queue";

    @Bean public DirectExchange eventsExchange() { return ExchangeBuilder.directExchange(EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange dlxExchange() { return ExchangeBuilder.directExchange(DLX_EXCHANGE_NAME).durable(true).build(); }
    @Bean public DirectExchange sagaExchange() { return ExchangeBuilder.directExchange(SAGA_EXCHANGE).durable(true).build(); }

    @Bean
    public Queue enrollmentQueue() {
        return QueueBuilder.durable(QUEUE_NAME)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY).build();
    }
    @Bean public Queue dlqQueue() { return QueueBuilder.durable(DLQ_QUEUE_NAME).build(); }
    @Bean
    public Queue enrollmentConfirmedQueue() {
        return QueueBuilder.durable(CONFIRMED_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE_NAME)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY).build();
    }
    @Bean public Binding enrollmentBinding() { return BindingBuilder.bind(enrollmentQueue()).to(eventsExchange()).with(ROUTING_KEY); }
    @Bean public Binding dlqBinding() { return BindingBuilder.bind(dlqQueue()).to(dlxExchange()).with(DLQ_ROUTING_KEY); }
    @Bean public Binding confirmedBinding() { return BindingBuilder.bind(enrollmentConfirmedQueue()).to(sagaExchange()).with(CONFIRMED_ROUTING_KEY); }
}
'''

# --- Домены ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/domain/InboxMessageEntity.java"] = '''package com.edu.achievement.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inbox_messages",
       uniqueConstraints = @UniqueConstraint(name = "uk_inbox_event_handler",
                                             columnNames = {"event_id", "handler_id"}))
public class InboxMessageEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "event_id", nullable = false) private UUID eventId;
    @Column(name = "handler_id", nullable = false, length = 100) private String handlerId;
    @Column(nullable = false) private Instant processedAt = Instant.now();

    public InboxMessageEntity() {}
    public InboxMessageEntity(UUID e, String h) { this.eventId = e; this.handlerId = h; }
    public Long getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getHandlerId() { return handlerId; }
    public Instant getProcessedAt() { return processedAt; }
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/domain/AchievementEntity.java"] = '''package com.edu.achievement.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "achievements")
public class AchievementEntity {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long enrollmentId;

    @Column(nullable = false) private Long userId;
    @Column(nullable = false) private Long courseId;
    @Column(nullable = false) private String achievementCode;
    @Column(nullable = false) private String achievementTitle;
    @Column(nullable = false) private String status;
    @Column(nullable = false) private String actionType;
    private String sourceEventId;

    @Column(nullable = false) private Instant createdAt = Instant.now();

    public AchievementEntity() {}

    public AchievementEntity(Long enrollmentId, Long userId, Long courseId,
                             String achievementCode, String achievementTitle,
                             String status, String actionType, String sourceEventId) {
        this.enrollmentId = enrollmentId;
        this.userId = userId;
        this.courseId = courseId;
        this.achievementCode = achievementCode;
        this.achievementTitle = achievementTitle;
        this.status = status;
        this.actionType = actionType;
        this.sourceEventId = sourceEventId;
    }

    public Long getId() { return id; }
    public Long getEnrollmentId() { return enrollmentId; }
    public Long getUserId() { return userId; }
    public Long getCourseId() { return courseId; }
    public String getAchievementCode() { return achievementCode; }
    public String getAchievementTitle() { return achievementTitle; }
    public String getStatus() { return status; }
    public String getActionType() { return actionType; }
    public String getSourceEventId() { return sourceEventId; }
    public Instant getCreatedAt() { return createdAt; }
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/repository/InboxMessageRepository.java"] = '''package com.edu.achievement.repository;

import com.edu.achievement.domain.InboxMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface InboxMessageRepository extends JpaRepository<InboxMessageEntity, Long> {
    boolean existsByEventIdAndHandlerId(UUID eventId, String handlerId);
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/repository/AchievementRepository.java"] = '''package com.edu.achievement.repository;

import com.edu.achievement.domain.AchievementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AchievementRepository extends JpaRepository<AchievementEntity, Long> {
    long countByActionType(String actionType);
}
'''

# --- DTO ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/dto/AchievementResponse.java"] = '''package com.edu.achievement.dto;

import com.edu.achievement.domain.AchievementEntity;
import java.time.Instant;

public record AchievementResponse(
        Long id, Long enrollmentId, Long userId, Long courseId,
        String achievementCode, String achievementTitle,
        String status, String actionType, String sourceEventId, Instant createdAt
) {
    public static AchievementResponse fromEntity(AchievementEntity e) {
        return new AchievementResponse(
                e.getId(), e.getEnrollmentId(), e.getUserId(), e.getCourseId(),
                e.getAchievementCode(), e.getAchievementTitle(),
                e.getStatus(), e.getActionType(), e.getSourceEventId(), e.getCreatedAt());
    }
}
'''

OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/dto/AchievementOfferResponse.java"] = '''package com.edu.achievement.dto;

public record AchievementOfferResponse(
        Long courseId, String achievementCode, String achievementTitle, String description
) {}
'''

# --- Service (issue idempotently) ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/service/AchievementHandlerService.java"] = '''package com.edu.achievement.service;

import com.edu.achievement.domain.AchievementEntity;
import com.edu.achievement.domain.InboxMessageEntity;
import com.edu.achievement.dto.AchievementResponse;
import com.edu.achievement.repository.AchievementRepository;
import com.edu.achievement.repository.InboxMessageRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;

@Service
public class AchievementHandlerService {

    private static final Logger log = LoggerFactory.getLogger(AchievementHandlerService.class);

    public static final String HANDLER_CONFIRMED = "achievement-confirmed-handler";

    private final InboxMessageRepository inboxRepository;
    private final AchievementRepository achievementRepository;
    private final EntityManager entityManager;
    private final boolean isPostgres;

    public AchievementHandlerService(InboxMessageRepository ir, AchievementRepository ar,
                                     EntityManager em, DataSource ds) {
        this.inboxRepository = ir;
        this.achievementRepository = ar;
        this.entityManager = em;
        boolean pg = false;
        try (Connection c = ds.getConnection()) {
            pg = c.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
        } catch (Exception ignored) {}
        this.isPostgres = pg;
    }

    @Transactional
    public boolean issueIdempotently(UUID eventId, Long enrollmentId, Long userId, Long courseId) {
        if (isPostgres) {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
                    .setParameter("lockKey", eventId.toString() + ":" + HANDLER_CONFIRMED)
                    .getSingleResult();
        }
        if (inboxRepository.existsByEventIdAndHandlerId(eventId, HANDLER_CONFIRMED)) {
            log.info("Achievement inbox deduplicated eventId={}", eventId);
            return false;
        }
        inboxRepository.saveAndFlush(new InboxMessageEntity(eventId, HANDLER_CONFIRMED));
        achievementRepository.saveAndFlush(new AchievementEntity(
                enrollmentId, userId, courseId,
                "COURSE_COMPLETED_" + courseId,
                "Course completion achievement",
                "ISSUED",
                "ISSUED_ON_CONFIRMED",
                eventId.toString()));
        return true;
    }

    @Transactional(readOnly = true)
    public List<AchievementResponse> getAll() {
        return achievementRepository.findAll().stream().map(AchievementResponse::fromEntity).toList();
    }
}
'''

# --- Messaging: EnrollmentConfirmedListener (адаптирован) ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/messaging/EnrollmentConfirmedListener.java"] = '''package com.edu.achievement.messaging;

import com.edu.achievement.config.RabbitTopologyConfig;
import com.edu.achievement.service.AchievementHandlerService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class EnrollmentConfirmedListener {

    private static final Logger log = LoggerFactory.getLogger(EnrollmentConfirmedListener.class);
    private final AchievementHandlerService handler;
    private final ObjectMapper om;

    private final AtomicBoolean crashBeforeAckOnce = new AtomicBoolean(false);
    private final AtomicInteger deliveryCount = new AtomicInteger(0);
    private final AtomicInteger duplicateSkipped = new AtomicInteger(0);

    public EnrollmentConfirmedListener(AchievementHandlerService h, ObjectMapper o) {
        this.handler = h; this.om = o;
    }

    public void configure(Boolean crashOnce, boolean resetCounters) {
        if (crashOnce != null) this.crashBeforeAckOnce.set(crashOnce);
        if (resetCounters) { deliveryCount.set(0); duplicateSkipped.set(0); }
    }

    public Map<String, Object> counters() {
        return Map.of("crashBeforeAckOnce", crashBeforeAckOnce.get(),
                "deliveryCount", deliveryCount.get(),
                "duplicateSkippedCount", duplicateSkipped.get());
    }

    @RabbitListener(queues = RabbitTopologyConfig.CONFIRMED_QUEUE)
    public void onConfirmed(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        deliveryCount.incrementAndGet();
        try {
            JsonNode n = om.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String eventIdStr = n.path("eventId").asText("");
            long enrollmentId = n.path("enrollmentId").asLong(-1);
            long courseId = n.path("courseId").asLong(-1);
            long userId = n.path("userId").asLong(-1);

            if (eventIdStr.isBlank() || enrollmentId <= 0 || courseId <= 0 || userId <= 0) {
                channel.basicReject(tag, false); return;
            }

            boolean issued = handler.issueIdempotently(
                    UUID.fromString(eventIdStr), enrollmentId, userId, courseId);
            if (!issued) duplicateSkipped.incrementAndGet();

            if (crashBeforeAckOnce.compareAndSet(true, false)) {
                log.warn("Simulated redelivery of EnrollmentConfirmed eventId={}", eventIdStr);
                channel.basicNack(tag, false, true); return;
            }
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("EnrollmentConfirmed error: {}", ex.getMessage());
            channel.basicReject(tag, false);
        }
    }
}
'''

# --- Controller ---
OVERRIDES[f"{ACH}/src/main/java/com/edu/achievement/controller/AchievementController.java"] = '''package com.edu.achievement.controller;

import com.edu.achievement.config.RabbitTopologyConfig;
import com.edu.achievement.dto.AchievementOfferResponse;
import com.edu.achievement.messaging.EnrollmentConfirmedListener;
import com.edu.achievement.repository.AchievementRepository;
import com.edu.achievement.repository.InboxMessageRepository;
import com.edu.achievement.service.AchievementHandlerService;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@RestController
@RequestMapping("/api")
public class AchievementController {

    private final AchievementHandlerService handlerService;
    private final EnrollmentConfirmedListener listener;
    private final AchievementRepository achievementRepository;
    private final InboxMessageRepository inboxRepository;
    private final AmqpAdmin amqpAdmin;

    private final AtomicInteger forcedStatus = new AtomicInteger(0);
    private final AtomicLong forcedDelayMs = new AtomicLong(0);

    public AchievementController(AchievementHandlerService h,
                                 EnrollmentConfirmedListener l,
                                 AchievementRepository a,
                                 InboxMessageRepository i,
                                 AmqpAdmin amqpAdmin) {
        this.handlerService = h; this.listener = l;
        this.achievementRepository = a; this.inboxRepository = i; this.amqpAdmin = amqpAdmin;
    }

    /** Данные Варианта 1 для API 2.0 (предложение достижения). */
    @GetMapping("/achievements/offer")
    public ResponseEntity<?> getAchievementOffer(
            @RequestParam(name = "courseId", defaultValue = "1") Long courseId,
            @RequestHeader(name = "API-Version", defaultValue = "2.0") String apiVersion)
            throws InterruptedException {
        long delay = forcedDelayMs.get();
        if (delay > 0) Thread.sleep(delay);
        int forced = forcedStatus.get();
        if (forced > 0) {
            return ResponseEntity.status(forced).body(Map.of(
                    "code", "ACHIEVEMENT_FORCED_ERROR",
                    "message", "Simulated achievement-service failure " + forced));
        }
        return ResponseEntity.ok(new AchievementOfferResponse(
                courseId,
                "COURSE_COMPLETED_" + courseId,
                "Course completion achievement",
                "Awarded for successfully completing the course"));
    }

    @GetMapping("/achievements")
    public List<?> getAll() { return handlerService.getAll(); }

    @PostMapping("/debug/config")
    public Map<String, Object> configure(
            @RequestParam(required = false) Integer forcedStatus,
            @RequestParam(required = false) Long forcedDelayMs,
            @RequestParam(required = false) Boolean crashBeforeAckOnce,
            @RequestParam(defaultValue = "false") boolean resetCounters) {
        if (forcedStatus != null) this.forcedStatus.set(forcedStatus);
        if (forcedDelayMs != null) this.forcedDelayMs.set(forcedDelayMs);
        listener.configure(crashBeforeAckOnce, resetCounters);
        return getStats();
    }

    @GetMapping("/debug/stats")
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>(listener.counters());
        stats.put("forcedStatus", forcedStatus.get());
        stats.put("forcedDelayMs", forcedDelayMs.get());
        stats.put("inboxCount", inboxRepository.count());
        stats.put("issuedOnConfirmedCount",
                achievementRepository.countByActionType("ISSUED_ON_CONFIRMED"));
        stats.put("achievements", handlerService.getAll());
        return stats;
    }

    @PostMapping("/debug/reset-db")
    public Map<String, Object> resetDb() {
        forcedStatus.set(0);
        forcedDelayMs.set(0);
        inboxRepository.deleteAll();
        achievementRepository.deleteAll();
        try { amqpAdmin.purgeQueue(RabbitTopologyConfig.CONFIRMED_QUEUE, false); }
        catch (Exception ignored) {}
        listener.configure(false, true);
        return getStats();
    }
}
'''

# ============================================================
# 4. POSTMAN.JSON (полностью переписан под Вариант 1)
# ============================================================
# Сократим только ключевые коллекции; полная версия генерируется ниже.
import json as _json

POSTMAN = {
    "info": {
        "name": "ЛР №5 — Вариант 1 (Достижения)",
        "description": "Проверки заданий 1–17 и варианта 1",
        "schema": "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"
    },
    "variable": [
        {"key": "gateway_url", "value": "http://localhost:8080"},
        {"key": "catalog_url", "value": "http://localhost:8081"},
        {"key": "enrollment_url", "value": "http://localhost:8082"},
        {"key": "achievement_url", "value": "http://localhost:8083"},
        {"key": "payment_url", "value": "http://localhost:8085"},
        {"key": "student_token", "value": ""},
        {"key": "teacher_token", "value": ""},
        {"key": "admin_token", "value": ""},
        {"key": "bad_token", "value": ""},
        {"key": "last_saga_id", "value": ""}
    ],
    "item": []
}

def _mk_item(name, method, url, headers=None, body=None, tests=None, prereq=None):
    it = {"name": name, "request": {"method": method, "header": headers or [], "url": url}}
    if body is not None:
        it["request"]["body"] = {"mode": "raw", "raw": body,
                                 "options": {"raw": {"language": "json"}}}
    ev = []
    if prereq: ev.append({"listen": "prerequest", "script": {"type": "text/javascript", "exec": prereq}})
    if tests:  ev.append({"listen": "test", "script": {"type": "text/javascript", "exec": tests}})
    if ev: it["event"] = ev
    it["response"] = []
    return it

def _j(obj): return _json.dumps(obj)

# 00. Утилиты
utils = {"name": "00. Утилиты", "item": [
    _mk_item("0.1 Сбросить catalog", "POST", "{{catalog_url}}/api/debug/reset-db",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("0.2 Сбросить payment", "POST", "{{payment_url}}/api/debug/reset-db",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("0.3 Сбросить enrollment", "POST", "{{enrollment_url}}/api/debug/reset-db",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("0.4 Сбросить achievement", "POST", "{{achievement_url}}/api/debug/reset-db",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("0.5 JWT STUDENT (101)", "POST", "{{gateway_url}}/auth/token",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"userId":101,"role":"STUDENT"}',
             tests=["pm.collectionVariables.set('student_token', pm.response.json().token);"]),
    _mk_item("0.6 JWT TEACHER (201)", "POST", "{{gateway_url}}/auth/token",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"userId":201,"role":"TEACHER"}',
             tests=["pm.collectionVariables.set('teacher_token', pm.response.json().token);"]),
    _mk_item("0.7 JWT ADMIN (1)", "POST", "{{gateway_url}}/auth/token",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"userId":1,"role":"ADMIN"}',
             tests=["pm.collectionVariables.set('admin_token', pm.response.json().token);"]),
]}
POSTMAN["item"].append(utils)

# 01-05. Saga: SUCCESS, DECLINED
g01 = {"name": "01–05. Saga SUCCESS / DECLINED / идемпотентность", "item": [
    _mk_item("5.1 Старт SUCCESS", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"paid-ok-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}',
             tests=["pm.test('202', () => pm.response.to.have.status(202));",
                    "pm.collectionVariables.set('last_saga_id', pm.response.json().sagaId);"]),
    _mk_item("5.2 Сага CONFIRMED (подождать 2с)", "GET", "{{gateway_url}}/api/sagas/{{last_saga_id}}",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["const j = pm.response.json();",
                    "pm.test('CONFIRMED', () => pm.expect(j.state).to.eql('CONFIRMED'));",
                    "pm.test('seatReserved', () => pm.expect(j.seatReserved).to.eql(true));",
                    "pm.test('paymentDebited', () => pm.expect(j.paymentDebited).to.eql(true));"]),
    _mk_item("4.1 Replay RESERVE", "POST",
             "{{enrollment_url}}/api/debug/sagas/{{last_saga_id}}/replay-command?type=RESERVE",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("4.2 Replay DEBIT", "POST",
             "{{enrollment_url}}/api/debug/sagas/{{last_saga_id}}/replay-command?type=DEBIT",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("4.4 Catalog dedup", "GET", "{{catalog_url}}/api/debug/stats",
             tests=["const j = pm.response.json();",
                    "pm.test('dup >= 1', () => pm.expect(j.duplicateCommandsIgnored).to.be.at.least(1));",
                    "pm.test('1 reserve', () => pm.expect(j.reservationsReserved).to.eql(1));"]),
    _mk_item("4.5 Payment dedup", "GET", "{{payment_url}}/api/debug/stats",
             tests=["const j = pm.response.json();",
                    "pm.test('paid 1', () => pm.expect(j.paidCount).to.eql(1));"]),
    _mk_item("5.3 Старт DECLINED", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"paid-dec-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"DECLINED"}',
             tests=["pm.test('202', () => pm.response.to.have.status(202));",
                    "pm.collectionVariables.set('last_saga_id', pm.response.json().sagaId);"]),
    _mk_item("5.4 Сага CANCELLED (2с)", "GET", "{{gateway_url}}/api/sagas/{{last_saga_id}}",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["const j = pm.response.json();",
                    "pm.test('CANCELLED', () => pm.expect(j.state).to.eql('CANCELLED'));",
                    "pm.test('seatReleased', () => pm.expect(j.seatReleased).to.eql(true));",
                    "pm.test('paymentDebited=false', () => pm.expect(j.paymentDebited).to.eql(false));"]),
]}
POSTMAN["item"].append(g01)

# 06. Timeout + Late success
g06 = {"name": "06. Timeout оплаты и поздний успех", "item": [
    _mk_item("6.1 refundEnabled=true", "POST", "{{payment_url}}/api/debug/config?refundEnabled=true",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("6.2 DELAYED 4000 / timeout 1500", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"paid-timeout-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":4000,"paymentTimeoutMs":1500}',
             tests=["pm.collectionVariables.set('last_saga_id', pm.response.json().sagaId);"]),
    _mk_item("6.3 COMPENSATING (2с)", "GET", "{{gateway_url}}/api/sagas/{{last_saga_id}}",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["const j = pm.response.json();",
                    "pm.test('timedOut', () => pm.expect(j.timedOut).to.eql(true));",
                    "pm.test('COMPENSATING|CANCELLED', () => pm.expect(['COMPENSATING','CANCELLED']).to.include(j.state));"]),
    _mk_item("6.4 CANCELLED (6с)", "GET", "{{gateway_url}}/api/sagas/{{last_saga_id}}",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["const j = pm.response.json();",
                    "pm.test('CANCELLED', () => pm.expect(j.state).to.eql('CANCELLED'));",
                    "pm.test('refunded', () => pm.expect(j.paymentRefunded).to.eql(true));"]),
]}
POSTMAN["item"].append(g06)

# 07. MANUAL_REVIEW
g07 = {"name": "07. MANUAL_REVIEW", "item": [
    _mk_item("7.1 refundEnabled=false", "POST", "{{payment_url}}/api/debug/config?refundEnabled=false",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("7.2 DELAYED 3000 / timeout 1200", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"paid-manual-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":3000,"paymentTimeoutMs":1200}',
             tests=["pm.collectionVariables.set('last_saga_id', pm.response.json().sagaId);"]),
    _mk_item("7.3 MANUAL_REVIEW (8с)", "GET", "{{gateway_url}}/api/sagas/{{last_saga_id}}",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["const j = pm.response.json();",
                    "pm.test('MANUAL_REVIEW', () => pm.expect(j.state).to.eql('MANUAL_REVIEW'));",
                    "pm.test('attempts=3', () => pm.expect(j.compensationAttempts).to.eql(3));"]),
    _mk_item("7.4 refundEnabled=true", "POST", "{{payment_url}}/api/debug/config?refundEnabled=true"),
]}
POSTMAN["item"].append(g07)

# 08-11. JWT + RBAC + X-Role
g08 = {"name": "08–11. JWT / RBAC / X-Role", "item": [
    _mk_item("9.1 Без токена -> 401", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"API-Version","value":"1.0"}],
             tests=["pm.test('401', () => pm.response.to.have.status(401));"]),
    _mk_item("9.2 Просроченный JWT", "POST", "{{gateway_url}}/auth/token",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"userId":101,"role":"STUDENT","ttlSeconds":-60}',
             tests=["pm.collectionVariables.set('bad_token', pm.response.json().token);"]),
    _mk_item("9.3 Просроченный -> 401", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{bad_token}}"},
                      {"key":"API-Version","value":"1.0"}],
             tests=["pm.test('401', () => pm.response.to.have.status(401));"]),
    _mk_item("9.4 Неверная подпись", "POST", "{{gateway_url}}/auth/token",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"userId":101,"role":"STUDENT","invalidSignature":true}',
             tests=["pm.collectionVariables.set('bad_token', pm.response.json().token);"]),
    _mk_item("9.5 Неверная подпись -> 401", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{bad_token}}"},
                      {"key":"API-Version","value":"1.0"}],
             tests=["pm.test('401', () => pm.response.to.have.status(401));"]),
    _mk_item("10.1 STUDENT записывает чужого -> 403", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"}],
             body='{"courseId":1,"userId":102}',
             tests=["pm.test('403', () => pm.response.to.have.status(403));"]),
    _mk_item("10.2 TEACHER меняет свой курс -> 200", "PUT", "{{gateway_url}}/api/courses/1",
             headers=[
                 {"key":"Authorization","value":"Bearer {{teacher_token}}"},
                 {"key":"Content-Type","value":"application/json"}],
             body='{"title":"Spring Boot Microservices","price":12000.0}',
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("10.3 TEACHER меняет чужой -> 403", "PUT", "{{gateway_url}}/api/courses/2",
             headers=[
                 {"key":"Authorization","value":"Bearer {{teacher_token}}"},
                 {"key":"Content-Type","value":"application/json"}],
             body='{"title":"Hack"}',
             tests=["pm.test('403', () => pm.response.to.have.status(403));"]),
    _mk_item("10.4 ADMIN меняет любой -> 200", "PUT", "{{gateway_url}}/api/courses/2",
             headers=[
                 {"key":"Authorization","value":"Bearer {{admin_token}}"},
                 {"key":"Content-Type","value":"application/json"}],
             body='{"title":"HighLoad Systems & Linux","price":18500.0}',
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("11.1 Прямо в catalog без JWT -> 401", "PUT", "{{catalog_url}}/api/courses/1",
             headers=[{"key":"Content-Type","value":"application/json"}],
             body='{"title":"Bypass"}',
             tests=["pm.test('401', () => pm.response.to.have.status(401));"]),
    _mk_item("11.2 STUDENT + X-Role: ADMIN -> 403", "PUT", "{{catalog_url}}/api/courses/1",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"X-Role","value":"ADMIN"},
                 {"key":"Content-Type","value":"application/json"}],
             body='{"title":"Spoof"}',
             tests=["pm.test('403', () => pm.response.to.have.status(403));"]),
]}
POSTMAN["item"].append(g08)

# 12. Достижения и Inbox
g12 = {"name": "12. EnrollmentConfirmed + Достижение (Вариант 1)", "item": [
    _mk_item("12.1 Сброс achievement", "POST", "{{achievement_url}}/api/debug/reset-db"),
    _mk_item("12.2 crashBeforeAckOnce=true", "POST",
             "{{achievement_url}}/api/debug/config?crashBeforeAckOnce=true&resetCounters=true",
             tests=["pm.test('200', () => pm.response.to.have.status(200));"]),
    _mk_item("12.3 DECLINED -> достижение не выдаётся", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"ach-declined-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"DECLINED"}'),
    _mk_item("12.4 После DECLINED issuedOnConfirmedCount == 0", "GET", "{{achievement_url}}/api/debug/stats",
             tests=["const j = pm.response.json();",
                    "pm.test('0 issued', () => pm.expect(j.issuedOnConfirmedCount).to.eql(0));"]),
    _mk_item("12.5 SUCCESS -> CONFIRMED -> EnrollmentConfirmed", "POST", "{{gateway_url}}/api/enrollments/paid",
             headers=[
                 {"key":"Authorization","value":"Bearer {{student_token}}"},
                 {"key":"Content-Type","value":"application/json"},
                 {"key":"Idempotency-Key","value":"ach-confirmed-1"}],
             body='{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}',
             tests=["pm.collectionVariables.set('last_saga_id', pm.response.json().sagaId);"]),
    _mk_item("12.6 deliveryCount>=2, issuedOnConfirmedCount==1, inboxCount==1",
             "GET", "{{achievement_url}}/api/debug/stats",
             tests=["const j = pm.response.json();",
                    "pm.test('deliveryCount>=2', () => pm.expect(j.deliveryCount).to.be.at.least(2));",
                    "pm.test('issued 1', () => pm.expect(j.issuedOnConfirmedCount).to.eql(1));",
                    "pm.test('inbox 1', () => pm.expect(j.inboxCount).to.eql(1));"]),
]}
POSTMAN["item"].append(g12)

# 13-17. API 1.0/2.0
g13 = {"name": "13–17. API 1.0/2.0, деградация", "item": [
    _mk_item("13.1 Без API-Version -> 400", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"}],
             tests=["pm.test('400', () => pm.response.to.have.status(400));"]),
    _mk_item("13.2 Версия 3.0 -> 400", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"},
                      {"key":"API-Version","value":"3.0"}],
             tests=["pm.test('400', () => pm.response.to.have.status(400));"]),
    _mk_item("13.3 API 1.0", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"},
                      {"key":"API-Version","value":"1.0"}],
             tests=["const j = pm.response.json();",
                    "pm.test('200 <1s', () => { pm.response.to.have.status(200); pm.expect(pm.response.responseTime).to.be.below(1000); });",
                    "pm.test('схема ЛР4', () => {",
                    "  pm.expect(j).to.have.all.keys('courseId','title','price');",
                    "  pm.expect(j.courseId).to.eql(1);",
                    "  pm.expect(j.price).to.eql(12000); });"]),
    _mk_item("14.1 Catalog получил API-Version=1.0", "GET", "{{catalog_url}}/api/simulation/stats",
             tests=["pm.test('1.0', () => pm.expect(pm.response.json().lastReceivedApiVersion).to.eql('1.0'));"]),
    _mk_item("15.1 API 2.0 + Достижение", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"},
                      {"key":"API-Version","value":"2.0"}],
             tests=["const j = pm.response.json();",
                    "pm.test('200 <1s', () => { pm.response.to.have.status(200); pm.expect(pm.response.responseTime).to.be.below(1000); });",
                    "pm.test('achievementAvailable=true', () => pm.expect(j.achievementAvailable).to.eql(true));",
                    "pm.test('code', () => pm.expect(j.availableAchievement.achievementCode).to.eql('COURSE_COMPLETED_1'));"]),
    _mk_item("16.1 Сломать achievement (503)", "POST", "{{achievement_url}}/api/debug/config?forcedStatus=503"),
    _mk_item("16.2 200 OK + achievementAvailable=false", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"},
                      {"key":"API-Version","value":"2.0"}],
             tests=["const j = pm.response.json();",
                    "pm.test('200', () => pm.response.to.have.status(200));",
                    "pm.test('achievementAvailable=false', () => pm.expect(j.achievementAvailable).to.eql(false));"]),
    _mk_item("16.3 Восстановить achievement", "POST", "{{achievement_url}}/api/debug/config?forcedStatus=0"),
    _mk_item("16.4 Сломать catalog (503)", "POST", "{{catalog_url}}/api/debug/config?forcedStatus=503"),
    _mk_item("16.5 Catalog 503 -> HTTP 503", "GET", "{{gateway_url}}/api/enrollment-offers?courseId=1",
             headers=[{"key":"Authorization","value":"Bearer {{student_token}}"},
                      {"key":"API-Version","value":"2.0"}],
             tests=["pm.test('503', () => pm.response.to.have.status(503));"]),
    _mk_item("16.6 Восстановить catalog", "POST", "{{catalog_url}}/api/debug/config?forcedStatus=0"),
    _mk_item("16.7 Сбросить CB", "POST", "{{enrollment_url}}/api/resilience/reset"),
]}
POSTMAN["item"].append(g13)

OVERRIDES["postman.json"] = _json.dumps(POSTMAN, ensure_ascii=False, indent=2)

# ============================================================
# 5. TEST_ALL_LAB5.SH (переписан)
# ============================================================
OVERRIDES["test_all_lab5.sh"] = '''#!/usr/bin/env bash
set -euo pipefail

GATEWAY_URL="${GATEWAY_URL:-http://localhost:8080}"
CATALOG_URL="${CATALOG_URL:-http://localhost:8081}"
ENROLLMENT_URL="${ENROLLMENT_URL:-http://localhost:8082}"
ACHIEVEMENT_URL="${ACHIEVEMENT_URL:-http://localhost:8083}"
PAYMENT_URL="${PAYMENT_URL:-http://localhost:8085}"
REPORT_FILE="${REPORT_FILE:-lab5_verification_report.txt}"

PASSED=0; FAILED=0
STUDENT_TOKEN=""; TEACHER1_TOKEN=""; ADMIN_TOKEN=""

ok()   { echo "  [OK]   $1" | tee -a "$REPORT_FILE"; PASSED=$((PASSED+1)); }
fail() { echo "  [FAIL] $1" | tee -a "$REPORT_FILE"; FAILED=$((FAILED+1)); }
assert_eq() { [ "$2" = "$3" ] && ok "$1: $2" || fail "$1: got '$2', want '$3'"; }
assert_ge() { [ -n "$2" ] && [ "$2" -ge "$3" ] 2>/dev/null && ok "$1: $2 >= $3" || fail "$1: got '$2', want >= $3"; }
json_get() { python3 -c 'import sys,json; d=json.loads(sys.stdin.read()); cur=d
for k in sys.argv[1].split("."):
  cur = cur[int(k)] if isinstance(cur,list) else cur.get(k)
print("" if cur is None else ("true" if cur is True else ("false" if cur is False else cur)))' "$1" 2>/dev/null || true; }

wait_service() { local n="$1" u="$2" r="${3:-35}"
  for _ in $(seq 1 "$r"); do
    code=$(curl -s -o /dev/null -w "%{http_code}" --max-time 2 "${u}/actuator/health" || echo "000")
    [ "$code" = "200" ] && return 0; sleep 1; done
  echo "[ОШИБКА] ${n} недоступен" >&2; return 1; }

check_all() {
  wait_service gateway "$GATEWAY_URL" 10
  wait_service catalog "$CATALOG_URL" 10
  wait_service enrollment "$ENROLLMENT_URL" 10
  wait_service achievement "$ACHIEVEMENT_URL" 10
  wait_service payment "$PAYMENT_URL" 10
}

issue_tokens() {
  STUDENT_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":101,"role":"STUDENT"}' | json_get token)
  TEACHER1_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":201,"role":"TEACHER"}' | json_get token)
  ADMIN_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":1,"role":"ADMIN"}' | json_get token)
}

reset_all() {
  curl -fsS -X POST "$CATALOG_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$PAYMENT_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/reset-db" >/dev/null
}

poll_saga() { local id="$1" exp="$2" tmo="${3:-15}" r=""
  for _ in $(seq 1 "$tmo"); do
    r=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/sagas/$id" 2>/dev/null || true)
    [ "$(echo "$r" | json_get state)" = "$exp" ] && { echo "$r"; return 0; }
    sleep 1; done
  echo "$r"
}

task_1_5() {
  echo -e "\\n=== [1-5] Saga SUCCESS / DECLINED ===" | tee -a "$REPORT_FILE"; reset_all
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: ok-1" -d '{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" CONFIRMED 10)
  assert_eq "Saga CONFIRMED" "$(echo "$end" | json_get state)" "CONFIRMED"
  assert_eq "seatReserved" "$(echo "$end" | json_get seatReserved)" "true"
  assert_eq "paymentDebited" "$(echo "$end" | json_get paymentDebited)" "true"
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/sagas/$s/replay-command?type=RESERVE" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/sagas/$s/replay-command?type=DEBIT" >/dev/null
  sleep 2
  cs=$(curl -fsS "$CATALOG_URL/api/debug/stats"); ps=$(curl -fsS "$PAYMENT_URL/api/debug/stats")
  assert_ge "Catalog dup >=1" "$(echo "$cs" | json_get duplicateCommandsIgnored)" 1
  assert_eq "Catalog reserved=1" "$(echo "$cs" | json_get reservationsReserved)" "1"
  assert_eq "Payment paid=1" "$(echo "$ps" | json_get paidCount)" "1"

  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: dec-1" -d '{"courseId":1,"userId":101,"paymentMode":"DECLINED"}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" CANCELLED 10)
  assert_eq "Saga CANCELLED" "$(echo "$end" | json_get state)" "CANCELLED"
  assert_eq "seatReleased" "$(echo "$end" | json_get seatReleased)" "true"
}

task_6() {
  echo -e "\\n=== [6] Timeout / late success ===" | tee -a "$REPORT_FILE"; reset_all
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: to-1" \
      -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":4000,"paymentTimeoutMs":1500}')
  s=$(echo "$r" | json_get sagaId)
  sleep 2
  mid=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/sagas/$s")
  assert_eq "timedOut" "$(echo "$mid" | json_get timedOut)" "true"
  end=$(poll_saga "$s" CANCELLED 10)
  assert_eq "CANCELLED" "$(echo "$end" | json_get state)" "CANCELLED"
  assert_eq "paymentRefunded" "$(echo "$end" | json_get paymentRefunded)" "true"
}

task_7() {
  echo -e "\\n=== [7] MANUAL_REVIEW + restart ===" | tee -a "$REPORT_FILE"; reset_all
  curl -fsS -X POST "$PAYMENT_URL/api/debug/config?refundEnabled=false" >/dev/null
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: mr-1" \
      -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":3000,"paymentTimeoutMs":1200}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" MANUAL_REVIEW 15)
  assert_eq "MANUAL_REVIEW" "$(echo "$end" | json_get state)" "MANUAL_REVIEW"
  assert_eq "attempts=3" "$(echo "$end" | json_get compensationAttempts)" "3"
  curl -fsS -X POST "$PAYMENT_URL/api/debug/config?refundEnabled=true" >/dev/null

  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: rs-1" \
      -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":9000,"paymentTimeoutMs":30000}')
  s=$(echo "$r" | json_get sagaId); sleep 3
  if command -v docker >/dev/null 2>&1 && [ -f docker-compose.yml ]; then
    docker compose restart enrollment >/dev/null || true
    wait_service enrollment "$ENROLLMENT_URL" 35
  fi
  end=$(poll_saga "$s" CONFIRMED 15)
  assert_eq "restart -> CONFIRMED" "$(echo "$end" | json_get state)" "CONFIRMED"
}

task_8_11() {
  echo -e "\\n=== [8-11] JWT / RBAC / X-Role ===" | tee -a "$REPORT_FILE"; reset_all
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Без JWT -> 401" "$code" "401"

  bad=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' \
        -d '{"userId":101,"role":"STUDENT","ttlSeconds":-60}' | json_get token)
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $bad" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Просроченный -> 401" "$code" "401"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$GATEWAY_URL/api/enrollments/paid" \
        -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
        -d '{"courseId":1,"userId":102}')
  assert_eq "STUDENT чужого -> 403" "$code" "403"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$GATEWAY_URL/api/courses/1" \
        -H "Authorization: Bearer $TEACHER1_TOKEN" -H "Content-Type: application/json" \
        -d '{"title":"SBM","price":12000}')
  assert_eq "TEACHER свой -> 200" "$code" "200"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$GATEWAY_URL/api/courses/2" \
        -H "Authorization: Bearer $TEACHER1_TOKEN" -H "Content-Type: application/json" \
        -d '{"title":"Hack"}')
  assert_eq "TEACHER чужой -> 403" "$code" "403"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$CATALOG_URL/api/courses/1" \
        -H "Content-Type: application/json" -d '{"title":"Bypass"}')
  assert_eq "Прямой без JWT -> 401" "$code" "401"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$CATALOG_URL/api/courses/1" \
        -H "Authorization: Bearer $STUDENT_TOKEN" -H "X-Role: ADMIN" \
        -H "Content-Type: application/json" -d '{"title":"Spoof"}')
  assert_eq "STUDENT+X-Role -> 403" "$code" "403"
}

task_12() {
  echo -e "\\n=== [12] EnrollmentConfirmed + Достижение ===" | tee -a "$REPORT_FILE"; reset_all
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?crashBeforeAckOnce=true&resetCounters=true" >/dev/null
  curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: ach-dec" -d '{"courseId":1,"userId":101,"paymentMode":"DECLINED"}' >/dev/null
  sleep 2
  s=$(curl -fsS "$ACHIEVEMENT_URL/api/debug/stats")
  assert_eq "После DECLINED issuedOnConfirmedCount=0" "$(echo "$s" | json_get issuedOnConfirmedCount)" "0"

  curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid" \
      -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json" \
      -H "Idempotency-Key: ach-ok" -d '{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}' >/dev/null
  sleep 3
  s=$(curl -fsS "$ACHIEVEMENT_URL/api/debug/stats")
  assert_ge "deliveryCount >= 2" "$(echo "$s" | json_get deliveryCount)" 2
  assert_eq "issued 1" "$(echo "$s" | json_get issuedOnConfirmedCount)" "1"
  assert_eq "inbox 1" "$(echo "$s" | json_get inboxCount)" "1"
}

task_13_17() {
  echo -e "\\n=== [13-17] API 1.0/2.0 ===" | tee -a "$REPORT_FILE"; reset_all
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Без API-Version -> 400" "$code" "400"
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 3.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "3.0 -> 400" "$code" "400"

  t0=$(date +%s%3N)
  v1=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  t1=$(date +%s%3N)
  assert_ge "API 1.0 < 1000ms" "$((1000 - (t1 - t0)))" 0
  assert_eq "API 1.0 title" "$(echo "$v1" | json_get title)" "Spring Boot Microservices"

  t0=$(date +%s%3N)
  v2=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  t1=$(date +%s%3N)
  assert_ge "API 2.0 < 1000ms" "$((1000 - (t1 - t0)))" 0
  assert_eq "achievementAvailable=true" "$(echo "$v2" | json_get achievementAvailable)" "true"
  assert_eq "achievementCode" "$(echo "$v2" | json_get availableAchievement.achievementCode)" "COURSE_COMPLETED_1"

  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?forcedStatus=503" >/dev/null
  deg=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "achievement unavailable -> achievementAvailable=false" "$(echo "$deg" | json_get achievementAvailable)" "false"
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?forcedStatus=0" >/dev/null

  curl -fsS -X POST "$CATALOG_URL/api/debug/config?forcedStatus=503" >/dev/null
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "catalog unavailable -> 503" "$code" "503"
  curl -fsS -X POST "$CATALOG_URL/api/debug/config?forcedStatus=0" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/resilience/reset" >/dev/null
}

print_usage() {
  cat <<EOF
Использование: bash test_all_lab5.sh <task|all>
  Задачи: 1-5 | 6 | 7 | 8-11 | 12 | 13-17 | all
EOF
}

[ $# -eq 0 ] && { print_usage; exit 0; }
: > "$REPORT_FILE"
echo "==== ПРОВЕРКА ЛР5 (ВАРИАНТ 1) — $(date) ====" | tee -a "$REPORT_FILE"
check_all; issue_tokens

for arg in "$@"; do
  case "$arg" in
    1-5|1|2|3|4|5) task_1_5 ;;
    6) task_6 ;;
    7) task_7 ;;
    8-11|8|9|10|11) task_8_11 ;;
    12) task_12 ;;
    13-17|13|14|15|16|17) task_13_17 ;;
    all) task_1_5; task_6; task_7; task_8_11; task_12; task_13_17 ;;
    *) print_usage; exit 1 ;;
  esac
done
echo "ИТОГ: passed=$PASSED, failed=$FAILED" | tee -a "$REPORT_FILE"
[ "$FAILED" -eq 0 ]
'''

# ============================================================
# 6. RUN.MD (переписан)
# ============================================================
OVERRIDES["run.md"] = "ЛР No5 - Вариант 1 (Достижения)"

# ============================================================
# 7. СБОРКА ИТОГОВОЙ СТРУКТУРЫ
# ============================================================
final_files = {}

for path, content in V3_FILES.items():
    if any(path.startswith(p) for p in DELETE_PREFIXES):
        continue
    new_path = path
    new_content = content
    for old, new in TEXT_REPLACES:
        new_path = new_path.replace(old, new)
        new_content = new_content.replace(old, new)
    final_files[new_path] = new_content

for path, content in OVERRIDES.items():
    final_files[path] = content

def main():
    base = Path(".")
    print(f"Генерация ({len(final_files)} файлов)...")
    old_sub = base / "subscription-service"
    if old_sub.exists():
        import shutil
        shutil.rmtree(old_sub)
        print("  [-] subscription-service/ (удалён)")
    for rel, content in final_files.items():
        p = base / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding="utf-8", newline="\n")
        print(f"  [+] {rel}")
    sh = base / "test_all_lab5.sh"
    if sh.exists():
        sh.chmod(0o755)
    print(f"\nГотово. Файлов: {len(final_files)}")

if __name__ == "__main__":
    main()
