package com.edu.enrollment;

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
                .setBody("{\"courseId\":1,\"title\":\"Spring Boot Microservices\",\"price\":12000.00}"));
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
                .setBody("{\"courseId\":1,\"title\":\"SBM\",\"price\":12000.00}"));
        mockAchievement.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\"courseId\":1,\"achievementCode\":\"COURSE_COMPLETED_1\","
                        + "\"achievementTitle\":\"Course completion achievement\",\"description\":\"Awarded\"}"));

        long t0 = System.currentTimeMillis();
        EnrollmentOfferV2Response ok = integrationService.fetchCourseOfferV2(1L, 0, 0, "2.0", "Bearer x").block();
        Assertions.assertTrue(System.currentTimeMillis() - t0 < 1000);
        Assertions.assertTrue(ok.achievementAvailable());
        Assertions.assertEquals("COURSE_COMPLETED_1", ok.availableAchievement().achievementCode());

        // Отказ achievement -> 200 OK + achievementAvailable=false
        mockCatalog.enqueue(new MockResponse().setResponseCode(200)
                .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .setBody("{\"courseId\":1,\"title\":\"SBM\",\"price\":12000.00}"));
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
