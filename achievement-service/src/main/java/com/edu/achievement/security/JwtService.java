package com.edu.achievement.security;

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
