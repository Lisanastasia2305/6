package com.edu.enrollment.client;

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
