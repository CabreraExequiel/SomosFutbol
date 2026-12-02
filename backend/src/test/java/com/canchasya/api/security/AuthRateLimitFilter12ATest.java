package com.canchasya.api.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthRateLimitFilter12ATest {
    private final TestClock clock = new TestClock();
    private AuthRateLimitFilter filter;
    private FilterChain chain;

    @BeforeEach
    void prepare() {
        filter = new AuthRateLimitFilter(clock, 2, 1, 2, 60_000L);
        chain = mock(FilterChain.class);
    }

    private MockHttpServletResponse call(String method, String path, String ip) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setRemoteAddr(ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        return res;
    }

    @Test
    void loginPermiteDosSolicitudesYDespuesResponde429() throws Exception {
        assertEquals(200, call("POST", "/api/auth/login", "127.0.0.1").getStatus());
        assertEquals(200, call("POST", "/api/auth/login", "127.0.0.1").getStatus());
        MockHttpServletResponse third = call("POST", "/api/auth/login", "127.0.0.1");
        assertEquals(429, third.getStatus());
        assertEquals("60", third.getHeader("Retry-After"));
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void distintasIpsTienenLimitesIndependientes() throws Exception {
        call("POST", "/api/auth/login", "127.0.0.1");
        call("POST", "/api/auth/login", "127.0.0.1");
        assertEquals(200, call("POST", "/api/auth/login", "127.0.0.2").getStatus());
    }

    @Test
    void limitesSeparadosParaRegistroYLogin() throws Exception {
        assertEquals(200, call("POST", "/api/auth/register", "127.0.0.1").getStatus());
        assertEquals(429, call("POST", "/api/auth/register", "127.0.0.1").getStatus());
        assertEquals(200, call("POST", "/api/auth/login", "127.0.0.1").getStatus());
    }

    @Test
    void googleTambienTieneLimite() throws Exception {
        call("POST", "/api/auth/google", "127.0.0.1");
        call("POST", "/api/auth/google", "127.0.0.1");
        assertEquals(429, call("POST", "/api/auth/google", "127.0.0.1").getStatus());
    }

    @Test
    void unaNuevaVentanaPermiteNuevosIntentos() throws Exception {
        call("POST", "/api/auth/login", "127.0.0.1");
        call("POST", "/api/auth/login", "127.0.0.1");
        assertEquals(429, call("POST", "/api/auth/login", "127.0.0.1").getStatus());
        clock.advance(60_001L);
        assertEquals(200, call("POST", "/api/auth/login", "127.0.0.1").getStatus());
    }

    @Test
    void otrasRutasYMetodosNoSeLimitan() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertEquals(200, call("GET", "/api/auth/login", "127.0.0.1").getStatus());
            assertEquals(200, call("POST", "/api/canchas", "127.0.0.1").getStatus());
        }
        verify(chain, times(10)).doFilter(any(), any());
    }

    private static final class TestClock extends Clock {
        private long now = 1_800_000_000_000L;
        void advance(long ms) { now += ms; }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now); }
    }
}
