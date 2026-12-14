package cl.duoc.barriodigital.bff.infrastructure.edge;

import cl.duoc.barriodigital.bff.infrastructure.config.SecurityJsonErrors;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;

/**
 * Límite de solicitudes por IP de origen (la que escribe el Gateway en {@code X-Source-Ip}). Las llamadas sin
 * {@code Authorization} son las públicas y tienen un tope menor. Al superarlo responde 429 con {@code Retry-After}.
 * Se registra dentro de la cadena de seguridad, después de CORS: así el 429 lleva los headers CORS y el navegador
 * puede leer el status y {@code Retry-After}. Lo que no vino del Gateway ya lo cortó {@link GatewaySecretFilter}.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final EdgeProperties.RateLimit limits;
    private final FixedWindowLimiter limiter;

    public RateLimitFilter(EdgeProperties properties) {
        this.limits = properties.getRateLimit();
        this.limiter = new FixedWindowLimiter(Clock.systemUTC());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !limits.isEnabled()
                || uri.equals("/actuator/health") || uri.startsWith("/actuator/health/")
                || uri.equals(JwksController.PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean authenticated = request.getHeader("Authorization") != null;
        String origin = origin(request);
        String key = (authenticated ? "auth:" : "public:") + origin;
        int limit = authenticated ? limits.getAuthenticatedPerMinute() : limits.getPublicPerMinute();
        FixedWindowLimiter.Decision decision = limiter.tryAcquire(key, limit);
        if (!decision.allowed()) {
            response.setHeader("Retry-After", Long.toString(decision.retryAfterSeconds()));
            SecurityJsonErrors.write(request, response, 429, "Too Many Requests",
                    "Superaste el limite de solicitudes. Reintenta en " + decision.retryAfterSeconds() + " segundos.");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String origin(HttpServletRequest request) {
        String fromGateway = request.getHeader("X-Source-Ip");
        if (fromGateway != null && !fromGateway.isBlank() && fromGateway.indexOf('\r') < 0 && fromGateway.indexOf('\n') < 0) {
            return fromGateway.trim();
        }
        return request.getRemoteAddr();
    }
}