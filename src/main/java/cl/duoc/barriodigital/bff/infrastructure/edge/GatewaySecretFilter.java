package cl.duoc.barriodigital.bff.infrastructure.edge;

import cl.duoc.barriodigital.bff.infrastructure.config.SecurityJsonErrors;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

/**
 * El BFF solo atiende lo que pasó por el Gateway: este es el header secreto que el Gateway sobrescribe en cada
 * llamada. Una llamada directa, sin el header o con otro valor, recibe 403 antes de leer rol, cuerpo o token.
 * Durante una rotación se aceptan dos secretos a la vez (separados por coma).
 * Quedan fuera los probes de salud y el JWKS (solo alcanzable dentro de la red).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class GatewaySecretFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Gateway-Secret";

    private final List<byte[]> expected;
    private final boolean enabled;

    public GatewaySecretFilter(EdgeProperties properties) {
        this.expected = Arrays.stream(properties.getGatewaySecret().split(","))
                .map(String::trim)
                .filter(secret -> !secret.isEmpty())
                .map(secret -> secret.getBytes(StandardCharsets.UTF_8))
                .toList();
        this.enabled = properties.isGatewaySecretRequired() || !expected.isEmpty();
        if (properties.isGatewaySecretRequired() && expected.isEmpty()) {
            throw new IllegalStateException(
                    "barriodigital.edge.gateway-secret es obligatorio (GATEWAY_SECRET): sin el, el BFF quedaria abierto");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled) {
            return true;
        }
        String uri = request.getRequestURI();
        return uri.equals("/actuator/health") || uri.startsWith("/actuator/health/") || uri.equals(JwksController.PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String presented = request.getHeader(HEADER);
        if (presented == null || !matches(presented)) {
            SecurityJsonErrors.write(request, response, 403, "Forbidden", "Acceso solo a traves del Gateway");
            return;
        }
        chain.doFilter(request, response);
    }

    /** Compara con todos los secretos vigentes, sin cortar en el primero que coincide. */
    private boolean matches(String presented) {
        byte[] candidate = presented.getBytes(StandardCharsets.UTF_8);
        boolean match = false;
        for (byte[] secret : expected) {
            match |= MessageDigest.isEqual(candidate, secret);
        }
        return match;
    }
}
