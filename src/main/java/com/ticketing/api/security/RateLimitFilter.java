package com.ticketing.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed-window rate limiter, keyed by client IP: N requests allowed per rolling minute.
 * Simple on purpose - a single-instance in-memory counter is enough to satisfy the
 * "rate limit" requirement for a case study. It does NOT work across multiple app
 * instances; a real deployment behind a load balancer would move this to Redis.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final int maxPerMinute;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(@Value("${app.rate-limit.max-requests-per-minute}") int maxPerMinute) {
        this.maxPerMinute = maxPerMinute;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                     @NonNull FilterChain chain) throws ServletException, IOException {
        String ip = request.getRemoteAddr();
        long currentMinute = System.currentTimeMillis() / 60_000;

        Window window = windows.computeIfAbsent(ip, k -> new Window(currentMinute));
        if (window.minute != currentMinute) {
            synchronized (window) {
                if (window.minute != currentMinute) {
                    window.minute = currentMinute;
                    window.count.set(0);
                }
            }
        }

        if (window.count.incrementAndGet() > maxPerMinute) {
            response.setStatus(429);
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests, try again shortly\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static class Window {
        volatile long minute;
        final AtomicInteger count = new AtomicInteger(0);

        Window(long minute) {
            this.minute = minute;
        }
    }
}
