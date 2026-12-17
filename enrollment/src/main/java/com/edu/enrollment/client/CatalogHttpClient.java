package com.edu.enrollment.client;

import com.edu.enrollment.dto.CourseOfferResponse;
import com.edu.enrollment.dto.SubscriptionOfferResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import reactor.core.publisher.Mono;

/**
 * Задание 14: Декларативный HTTP interface с реактивным результатом (Mono) для catalog,
 * заменяющий прямые вызовы WebClient и пробрасывающий API-Version и Authorization.
 */
@HttpExchange("/api/courses")
public interface CatalogHttpClient {

    @GetExchange("/{id}/offer")
    Mono<CourseOfferResponse> getCourseOffer(
            @PathVariable("id") Long id,
            @RequestParam(name = "delay", defaultValue = "0") long delayMs,
            @RequestParam(name = "status", defaultValue = "0") int statusOverride,
            @RequestHeader("API-Version") String apiVersion,
            @RequestHeader("Authorization") String authorization);

    @GetExchange("/{id}/subscription-plan")
    Mono<SubscriptionOfferResponse> getSubscriptionPlan(
            @PathVariable("id") Long id,
            @RequestParam(name = "delay", defaultValue = "0") long delayMs,
            @RequestHeader("API-Version") String apiVersion,
            @RequestHeader("Authorization") String authorization);
}
