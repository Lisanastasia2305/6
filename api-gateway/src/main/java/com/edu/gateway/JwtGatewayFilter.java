package com.edu.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

@Component
public class JwtGatewayFilter implements GlobalFilter, Ordered {

    private final SecretKey secretKey;
    private final String expectedIssuer;
    private final String expectedAudience;

    public JwtGatewayFilter(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.issuer}") String expectedIssuer,
            @Value("${jwt.audience}") String expectedAudience) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expectedIssuer = expectedIssuer;
        this.expectedAudience = expectedAudience;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (path.startsWith("/auth/") || path.startsWith("/actuator")) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return writeUnauthorized(exchange, "Missing or malformed Authorization Bearer token on Gateway");
        }

        String token = authHeader.substring(7).trim();
        try {
            Jwts.parser()   //задание 9
                    .verifyWith(secretKey)  //подпись
                    .requireIssuer(expectedIssuer)  //iss
                    .requireAudience(expectedAudience)  //aud
                    .build()
                    .parseSignedClaims(token);
        } catch (Exception ex) {  //автоматическая проверка парсером exp
            return writeUnauthorized(exchange, "Gateway JWT validation failed: " + ex.getMessage());
        }

        // Preserve path, Authorization, and API-Version; strip spoofed X-Role header.
        ServerHttpRequest sanitized = exchange.getRequest().mutate()
                .headers(h -> h.remove("X-Role"))
                .build();

        return chain.filter(exchange.mutate().request(sanitized).build());
    }

    private Mono<Void> writeUnauthorized(ServerWebExchange exchange, String message) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String safeMsg = message.replace("\"", "'").replace("\n", " ");
        String body = "{\"code\":\"GATEWAY_UNAUTHORIZED\",\"message\":\"" + safeMsg + "\"}";
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
