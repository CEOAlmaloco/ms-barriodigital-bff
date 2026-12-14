package cl.duoc.barriodigital.bff.infrastructure.edge;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Borde seguro (EP3.5-07): secreto del Gateway, claves de firma de la identidad interna y límites de solicitudes.
 * El secreto y las claves llegan por variables de entorno desde SSM; nunca se guardan en git.
 */
@Component
@ConfigurationProperties(prefix = "barriodigital.edge")
public class EdgeProperties {

    /** Valor que el Gateway escribe en {@code X-Gateway-Secret}. Admite varios, separados por coma, durante una rotación. */
    private String gatewaySecret = "";

    /** Si es true (por defecto), sin secreto configurado el BFF no arranca. Solo desarrollo y tests lo apagan. */
    private boolean gatewaySecretRequired = true;

    /**
     * Claves RSA privadas (PKCS8 DER en base64) separadas por coma. La primera firma; todas se publican en el JWKS,
     * así una clave nueva se agrega al inicio y la anterior sigue válida hasta que expiren sus tokens.
     */
    private String signingKeys = "";

    /**
     * Archivo con las mismas claves (una línea, separadas por coma). Si existe, manda sobre {@code signingKeys} y se
     * relee al cambiar: rotar una clave no requiere reiniciar el BFF.
     */
    private String signingKeysFile = "";

    /** Vida de cada token interno. Corta: cubre una llamada, no una sesión. */
    private Duration tokenTtl = Duration.ofSeconds(60);

    private String issuer = "barriodigital-bff";

    private final RateLimit rateLimit = new RateLimit();

    public String getGatewaySecret() {
        return gatewaySecret;
    }

    public void setGatewaySecret(String gatewaySecret) {
        this.gatewaySecret = gatewaySecret == null ? "" : gatewaySecret.trim();
    }

    public boolean isGatewaySecretRequired() {
        return gatewaySecretRequired;
    }

    public void setGatewaySecretRequired(boolean gatewaySecretRequired) {
        this.gatewaySecretRequired = gatewaySecretRequired;
    }

    public String getSigningKeys() {
        return signingKeys;
    }

    public void setSigningKeys(String signingKeys) {
        this.signingKeys = signingKeys == null ? "" : signingKeys.trim();
    }

    public String getSigningKeysFile() {
        return signingKeysFile;
    }

    public void setSigningKeysFile(String signingKeysFile) {
        this.signingKeysFile = signingKeysFile == null ? "" : signingKeysFile.trim();
    }

    public Duration getTokenTtl() {
        return tokenTtl;
    }

    public void setTokenTtl(Duration tokenTtl) {
        this.tokenTtl = tokenTtl;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    /** Límites por minuto y por IP de origen (la que escribe el Gateway en {@code X-Source-Ip}). */
    public static class RateLimit {

        private boolean enabled = true;
        /** Llamadas sin {@code Authorization}: las rutas públicas, más estrictas. */
        private int publicPerMinute = 20;
        /** Llamadas con {@code Authorization}. */
        private int authenticatedPerMinute = 300;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getPublicPerMinute() {
            return publicPerMinute;
        }

        public void setPublicPerMinute(int publicPerMinute) {
            this.publicPerMinute = publicPerMinute;
        }

        public int getAuthenticatedPerMinute() {
            return authenticatedPerMinute;
        }

        public void setAuthenticatedPerMinute(int authenticatedPerMinute) {
            this.authenticatedPerMinute = authenticatedPerMinute;
        }
    }
}