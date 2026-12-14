package cl.duoc.barriodigital.bff.infrastructure.edge;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Emite la identidad firmada que el BFF manda a cada servicio: corta, con audiencia del servicio destino y con los
 * headers de identidad que el servicio debe leer (el servicio los toma del token, no de lo que llegue en la red).
 */
@Component
public class ServiceTokenIssuer {

    /** Headers de identidad que viajan firmados dentro del claim {@code hdr}. */
    public static final List<String> IDENTITY_HEADERS =
            List.of("X-User-Id", "X-User-Roles", "X-User-Name", "X-User-Email", "X-Source-Ip");

    private final SigningKeyRing keys;
    private final EdgeProperties properties;
    private final Clock clock;

    @Autowired
    public ServiceTokenIssuer(SigningKeyRing keys, EdgeProperties properties) {
        this(keys, properties, Clock.systemUTC());
    }

    ServiceTokenIssuer(SigningKeyRing keys, EdgeProperties properties, Clock clock) {
        this.keys = keys;
        this.properties = properties;
        this.clock = clock;
    }

    /** Token para {@code audience} con la identidad que ya trae la llamada saliente. */
    public String issue(String audience, HttpHeaders outgoing) {
        Map<String, String> identity = new LinkedHashMap<>();
        for (String name : IDENTITY_HEADERS) {
            String value = outgoing.getFirst(name);
            if (value != null && !value.isBlank()) {
                identity.put(name, value);
            }
        }
        Date now = Date.from(clock.instant());
        Date expiresAt = Date.from(clock.instant().plus(properties.getTokenTtl()));
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.getIssuer())
                .audience(audience)
                .subject(identity.getOrDefault("X-User-Id", "anonymous"))
                .issueTime(now)
                .notBeforeTime(now)
                .expirationTime(expiresAt)
                .jwtID(UUID.randomUUID().toString())
                .claim("hdr", identity)
                .build();
        SigningKeyRing.Entry key = keys.active();
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID(key.kid()).build(),
                    claims);
            jwt.sign(new RSASSASigner(key.privateKey()));
            return jwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("No se pudo firmar la identidad interna", ex);
        }
    }
}