package com.edu.achievement.security;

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
