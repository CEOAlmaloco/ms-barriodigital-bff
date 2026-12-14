package cl.duoc.barriodigital.bff.infrastructure.edge;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Claves públicas con las que los servicios verifican la identidad interna. Solo llevan la parte pública.
 * El borde (Caddy) no publica {@code /internal/}: solo la alcanzan los servicios dentro de la red.
 */
@RestController
public class JwksController {

    public static final String PATH = "/internal/jwks.json";

    private final SigningKeyRing keys;

    public JwksController(SigningKeyRing keys) {
        this.keys = keys;
    }

    @GetMapping(PATH)
    public Map<String, Object> jwks() {
        return keys.jwks();
    }
}