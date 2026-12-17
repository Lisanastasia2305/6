package com.edu.enrollment.config;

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
