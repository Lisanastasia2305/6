package com.edu.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthTokenController {

    private final String defaultSecret;
    private final String defaultIssuer;
    private final String defaultAudience;

    public AuthTokenController(
            @Value("${jwt.secret}") String defaultSecret,
            @Value("${jwt.issuer}") String defaultIssuer,
            @Value("${jwt.audience}") String defaultAudience) {
        this.defaultSecret = defaultSecret;
        this.defaultIssuer = defaultIssuer;
        this.defaultAudience = defaultAudience;
    }

    public record TokenRequest(
            Long userId,
            String role,
            String issuer,
            String audience,
            Long ttlSeconds,
            Boolean invalidSignature
    ) {}

    @PostMapping("/token")
    public Map<String, Object> issueToken(@RequestBody TokenRequest req) {
        long userId = req.userId() != null ? req.userId() : 101L;
        String role = (req.role() != null && !req.role().isBlank()) ? req.role().toUpperCase() : "STUDENT";
        String iss = (req.issuer() != null && !req.issuer().isBlank()) ? req.issuer() : defaultIssuer;
        String aud = (req.audience() != null && !req.audience().isBlank()) ? req.audience() : defaultAudience;
        long ttl = req.ttlSeconds() != null ? req.ttlSeconds() : 3600L;
        boolean badSig = Boolean.TRUE.equals(req.invalidSignature());

        String secretToUse = badSig
                ? "wrong-secret-key-for-negative-signature-test-2026-hs256"
                : defaultSecret;
        SecretKey key = Keys.hmacShaKeyFor(secretToUse.getBytes(StandardCharsets.UTF_8));

        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttl);

        String token = Jwts.builder()
                .subject(String.valueOf(userId))
                .issuer(iss)
                .audience().add(aud).and()
                .claim("userId", userId)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("userId", userId);
        res.put("role", role);
        res.put("issuer", iss);
        res.put("audience", aud);
        res.put("expiresAt", exp.toString());
        res.put("invalidSignature", badSig);
        return res;
    }
}
