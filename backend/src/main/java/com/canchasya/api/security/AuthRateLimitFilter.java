package com.canchasya.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Limitador inicial y local de solicitudes de autenticación por IP observada por Servlet.
 * Por seguridad, NO confía en cabeceras X-Forwarded-For no verificadas.
 *
 * El estado es por proceso: no sustituye controles perimetrales o distribuidos.
 * Desactivado por defecto. Activar sólo en las pruebas locales de Etapa 12A.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@ConditionalOnProperty(name = "app.security.auth-rate-limit.enabled", havingValue = "true")
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_KEYS = 10_000;
    private static final long CLEANUP_PERIOD_MS = 60_000;

    private final Clock clock;
    private final int maxLogin;
    private final int maxRegister;
    private final int maxGoogle;
    private final long windowMs;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanup = new AtomicLong();

    @Autowired
    public AuthRateLimitFilter(
            Clock clock,
            @Value("${app.security.auth-rate-limit.login-per-minute:12}") int maxLogin,
            @Value("${app.security.auth-rate-limit.register-per-minute:5}") int maxRegister,
            @Value("${app.security.auth-rate-limit.google-per-minute:12}") int maxGoogle) {
        this(clock, maxLogin, maxRegister, maxGoogle, 60_000L);
    }

    // Constructor auxiliar para pruebas unitarias, sin servidor ni reloj real.
    AuthRateLimitFilter(Clock clock, int maxLogin, int maxRegister, int maxGoogle, long windowMs) {
        if (maxLogin < 1 || maxRegister < 1 || maxGoogle < 1 || windowMs < 1) {
            throw new IllegalArgumentException("Los límites deben ser positivos");
        }
        this.clock = clock;
        this.maxLogin = maxLogin;
        this.maxRegister = maxRegister;
        this.maxGoogle = maxGoogle;
        this.windowMs = windowMs;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod()) || endpoint(request) == null;
    }

    private static String endpoint(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        return switch (uri) {
            case "/api/auth/login" -> "login";
            case "/api/auth/register" -> "register";
            case "/api/auth/google" -> "google";
            default -> null;
        };
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String action = endpoint(request);
        int max = switch (action) {
            case "register" -> maxRegister;
            case "google" -> maxGoogle;
            default -> maxLogin;
        };
        long now = clock.millis();
        cleanupIfDue(now);

        // Una misma IP cuenta por endpoint. No leer X-Forwarded-For desde un cliente no confiable.
        String ip = request.getRemoteAddr();
        if (ip == null || ip.isBlank()) ip = "unknown";
        String key = action + "|" + ip;
        Window counter = windows.get(key);
        if (counter == null) {
            if (windows.size() >= MAX_KEYS) {
                reject(response, Math.max(1L, windowMs / 1000L));
                return;
            }
            Window created = new Window(now);
            Window prior = windows.putIfAbsent(key, created);
            counter = prior == null ? created : prior;
        }
        long waitMs = 0;
        synchronized (counter) {
            if (now < counter.startedAt || now - counter.startedAt >= windowMs) {
                counter.startedAt = now;
                counter.requests = 0;
            }
            if (counter.requests >= max) {
                waitMs = windowMs - (now - counter.startedAt);
            } else {
                counter.requests++;
            }
        }
        if (waitMs > 0) {
            reject(response, Math.max(1L, (waitMs + 999L) / 1000L));
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"message\":\"Demasiadas solicitudes. Intenta nuevamente mas tarde.\"}");
    }

    private void cleanupIfDue(long now) {
        long last = lastCleanup.get();
        if (now >= last && now - last >= CLEANUP_PERIOD_MS && lastCleanup.compareAndSet(last, now)) {
            windows.entrySet().removeIf(entry -> {
                Window w = entry.getValue();
                synchronized (w) {
                    return now - w.startedAt >= windowMs;
                }
            });
        }
    }

    private static final class Window {
        private long startedAt;
        private int requests;
        private Window(long now) { startedAt = now; }
    }
}
