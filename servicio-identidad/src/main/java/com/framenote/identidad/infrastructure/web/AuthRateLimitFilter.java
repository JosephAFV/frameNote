package com.framenote.identidad.infrastructure.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limita los intentos por IP en los endpoints sensibles de autenticación (ventana deslizante de 1 minuto)
 * para frenar ataques de fuerza bruta. Para varias réplicas convendría un almacén compartido (Redis).
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MS = 60_000;
    private static final java.util.Set<String> LIMITED = java.util.Set.of(
            "/api/auth/login", "/api/auth/register", "/api/auth/google", "/api/auth/password/forgot",
            "/api/auth/password/reset");

    private final int limit;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    public AuthRateLimitFilter(int limit) {
        this.limit = Math.max(1, limit);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !LIMITED.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = clientIp(request) + "|" + request.getRequestURI();
        long now = System.currentTimeMillis();
        Deque<Long> window = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        boolean allowed;
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > WINDOW_MS) window.pollFirst();
            allowed = window.size() < limit;
            if (allowed) window.addLast(now);
        }
        if (attempts.size() > 50_000) attempts.clear();
        if (!allowed) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"error\":\"Demasiados intentos. Espera un minuto e intenta de nuevo.\",\"code\":\"RATE_LIMITED\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    /** Nginx envía X-Real-IP y el gateway lo reenvía; los servicios no se publican, así que el encabezado es confiable. */
    private static String clientIp(HttpServletRequest request) {
        String real = request.getHeader("X-Real-IP");
        return real != null && !real.isBlank() ? real.trim() : request.getRemoteAddr();
    }
}
