package cl.duoc.barriodigital.bff.infrastructure.edge;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitFilterTest {

    private static EdgeProperties props(int publicLimit, int authLimit) {
        EdgeProperties props = new EdgeProperties();
        props.getRateLimit().setPublicPerMinute(publicLimit);
        props.getRateLimit().setAuthenticatedPerMinute(authLimit);
        return props;
    }

    private static MockHttpServletResponse call(RateLimitFilter filter, String ip, boolean auth, String path)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("X-Source-Ip", ip);
        if (auth) {
            request.addHeader("Authorization", "Bearer x");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void alSuperarElLimiteResponde429ConRetryAfter() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(props(2, 100));
        assertEquals(200, call(filter, "1.1.1.1", false, "/api/catalog/procedures").getStatus());
        assertEquals(200, call(filter, "1.1.1.1", false, "/api/catalog/procedures").getStatus());

        MockHttpServletResponse blocked = call(filter, "1.1.1.1", false, "/api/catalog/procedures");

        assertEquals(429, blocked.getStatus());
        long retry = Long.parseLong(blocked.getHeader("Retry-After"));
        assertTrue(retry >= 1 && retry <= 60);
        assertTrue(blocked.getContentAsString().contains("Reintenta en"));
    }

    @Test
    void cadaIpTieneSuPropioContador() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(props(1, 100));
        assertEquals(200, call(filter, "1.1.1.1", false, "/api/x").getStatus());
        assertEquals(429, call(filter, "1.1.1.1", false, "/api/x").getStatus());
        assertEquals(200, call(filter, "2.2.2.2", false, "/api/x").getStatus());
    }

    @Test
    void conTokenAplicaElLimiteMayor() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(props(1, 3));
        for (int i = 0; i < 3; i++) {
            assertEquals(200, call(filter, "1.1.1.1", true, "/api/requests").getStatus());
        }
        assertEquals(429, call(filter, "1.1.1.1", true, "/api/requests").getStatus());
    }

    @Test
    void healthNoSeLimita() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(props(1, 1));
        for (int i = 0; i < 5; i++) {
            assertEquals(200, call(filter, "1.1.1.1", false, "/actuator/health").getStatus());
        }
    }

    @Test
    void apagadoNoLimita() throws Exception {
        EdgeProperties props = props(1, 1);
        props.getRateLimit().setEnabled(false);
        RateLimitFilter filter = new RateLimitFilter(props);
        for (int i = 0; i < 5; i++) {
            assertEquals(200, call(filter, "1.1.1.1", false, "/api/x").getStatus());
        }
    }

    @Test
    void laVentanaSeReiniciaAlPasarElMinuto() {
        long[] now = {Instant.parse("2026-12-14T12:00:10Z").toEpochMilli()};
        Clock clock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochMilli(now[0]);
            }
        };
        FixedWindowLimiter limiter = new FixedWindowLimiter(clock);
        assertTrue(limiter.tryAcquire("k", 1).allowed());
        FixedWindowLimiter.Decision denied = limiter.tryAcquire("k", 1);
        assertFalse(denied.allowed());
        assertEquals(50, denied.retryAfterSeconds());
        now[0] += 51_000;
        assertTrue(limiter.tryAcquire("k", 1).allowed());
    }
}