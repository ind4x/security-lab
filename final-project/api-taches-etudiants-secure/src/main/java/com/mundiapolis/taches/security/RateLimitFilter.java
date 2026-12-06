package com.mundiapolis.taches.security;

import java.io.IOException;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Limitation de debit par adresse IP sur les endpoints d'authentification (F-10).
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_TRACKED_IPS = 10_000;

    @Value("${app.ratelimit.auth-max-requests:20}")
    private int maxAuthRequests;

    private final ConcurrentHashMap<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !resolvePath(request).startsWith("/api/auth/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String clientIp = request.getRemoteAddr();
        long now = System.currentTimeMillis();

        if (!buckets.containsKey(clientIp) && buckets.size() >= MAX_TRACKED_IPS) {
            evictExpiredBuckets(now);
            if (buckets.size() >= MAX_TRACKED_IPS) {
                log.warn("Capacite maximale du rate limiter atteinte ({} IPs), rejet de IP={}", MAX_TRACKED_IPS, clientIp);
                writeTooManyRequests(response);
                return;
            }
        }

        Deque<Long> timestamps = buckets.computeIfAbsent(clientIp, k -> new ConcurrentLinkedDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > WINDOW_MS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAuthRequests) {
                log.warn("Rate limit depasse pour IP={} sur {}", clientIp, resolvePath(request));
                writeTooManyRequests(response);
                return;
            }
            timestamps.addLast(now);
        }

        filterChain.doFilter(request, response);
    }

    private void evictExpiredBuckets(long now) {
        buckets.entrySet().removeIf(entry -> {
            Deque<Long> queue = entry.getValue();
            synchronized (queue) {
                while (!queue.isEmpty() && now - queue.peekFirst() > WINDOW_MS) {
                    queue.pollFirst();
                }
                return queue.isEmpty();
            }
        });
    }

    private void writeTooManyRequests(HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"trop de requetes, reessayez plus tard\"}");
    }

    private String resolvePath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        return (servletPath != null && !servletPath.isEmpty()) ? servletPath : request.getRequestURI();
    }

    public void reset() {
        buckets.clear();
    }
}
