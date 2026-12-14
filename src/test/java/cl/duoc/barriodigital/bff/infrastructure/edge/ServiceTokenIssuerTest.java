package cl.duoc.barriodigital.bff.infrastructure.edge;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceTokenIssuerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void emiteTokenCortoConAudienciaIdentidadYFirmaVerificableConElJwks() throws Exception {
        SigningKeyRing ring = new SigningKeyRing(EdgeTestKeys.props(EdgeTestKeys.newKey()));
        ServiceTokenIssuer issuer = new ServiceTokenIssuer(ring, EdgeTestKeys.props(""), CLOCK);
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Id", "u-1");
        headers.set("X-User-Roles", "Admin");
        headers.set("X-Source-Ip", "203.0.113.9");
        headers.set("X-Otro", "no-viaja");

        SignedJWT jwt = SignedJWT.parse(issuer.issue("report", headers));

        RSAKey published = (RSAKey) JWKSet.parse(ring.jwks()).getKeyByKeyId(jwt.getHeader().getKeyID());
        assertTrue(jwt.verify(new RSASSAVerifier(published)));
        assertEquals(List.of("report"), jwt.getJWTClaimsSet().getAudience());
        assertEquals("barriodigital-bff", jwt.getJWTClaimsSet().getIssuer());
        assertEquals(60_000L,
                jwt.getJWTClaimsSet().getExpirationTime().getTime() - jwt.getJWTClaimsSet().getIssueTime().getTime());
        Map<String, Object> hdr = jwt.getJWTClaimsSet().getJSONObjectClaim("hdr");
        assertEquals("u-1", hdr.get("X-User-Id"));
        assertEquals("Admin", hdr.get("X-User-Roles"));
        assertEquals("203.0.113.9", hdr.get("X-Source-Ip"));
        assertFalse(hdr.containsKey("X-Otro"));
    }

    @Test
    void cadaTokenTieneJtiPropio() throws Exception {
        ServiceTokenIssuer issuer = new ServiceTokenIssuer(
                new SigningKeyRing(EdgeTestKeys.props("")), EdgeTestKeys.props(""), CLOCK);
        String a = SignedJWT.parse(issuer.issue("catalog", new HttpHeaders())).getJWTClaimsSet().getJWTID();
        String b = SignedJWT.parse(issuer.issue("catalog", new HttpHeaders())).getJWTClaimsSet().getJWTID();
        assertNotEquals(a, b);
    }

    @Test
    void rotacion_laClaveNuevaFirmaYLaAnteriorSigueEnElJwks() throws Exception {
        String old = EdgeTestKeys.newKey();
        String fresh = EdgeTestKeys.newKey();
        String oldKid = new SigningKeyRing(EdgeTestKeys.props(old)).active().kid();

        SigningKeyRing rotated = new SigningKeyRing(EdgeTestKeys.props(fresh + "," + old));
        ServiceTokenIssuer issuer = new ServiceTokenIssuer(rotated, EdgeTestKeys.props(""), CLOCK);
        SignedJWT jwt = SignedJWT.parse(issuer.issue("requests", new HttpHeaders()));

        assertNotEquals(oldKid, jwt.getHeader().getKeyID());
        JWKSet set = JWKSet.parse(rotated.jwks());
        assertEquals(2, set.getKeys().size());
        assertTrue(set.getKeyByKeyId(oldKid) != null);
    }

    @Test
    void jwksNoPublicaParteDeClavePrivada() throws Exception {
        String json = new SigningKeyRing(EdgeTestKeys.props("")).jwks().toString();
        assertFalse(json.contains("\"d\""));
        assertFalse(json.contains("\"p\""));
    }

    @Test
    void claveInvalidaFallaAlArrancar() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new SigningKeyRing(EdgeTestKeys.props("no-es-una-clave")));
    }

    @Test
    void rotacion_elArchivoDeClavesSeRelee_sinReiniciar(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        String old = EdgeTestKeys.newKey();
        String fresh = EdgeTestKeys.newKey();
        java.nio.file.Path file = dir.resolve("signing-keys");
        java.nio.file.Files.writeString(file, old);
        java.nio.file.Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(1_000));
        EdgeProperties props = EdgeTestKeys.props("");
        props.setSigningKeysFile(file.toString());
        SigningKeyRing ring = new SigningKeyRing(props, java.time.Duration.ZERO);
        String oldKid = ring.active().kid();
        assertEquals(1, JWKSet.parse(ring.jwks()).getKeys().size());

        java.nio.file.Files.writeString(file, fresh + "," + old);
        java.nio.file.Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(2_000));

        assertNotEquals(oldKid, ring.active().kid());
        assertEquals(2, JWKSet.parse(ring.jwks()).getKeys().size());
    }

    @Test
    void archivoRotoConservaLasClavesAnteriores(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        java.nio.file.Path file = dir.resolve("signing-keys");
        java.nio.file.Files.writeString(file, EdgeTestKeys.newKey());
        java.nio.file.Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(1_000));
        EdgeProperties props = EdgeTestKeys.props("");
        props.setSigningKeysFile(file.toString());
        SigningKeyRing ring = new SigningKeyRing(props, java.time.Duration.ZERO);
        String kid = ring.active().kid();

        java.nio.file.Files.writeString(file, "basura");
        java.nio.file.Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(2_000));

        assertEquals(kid, ring.active().kid());
    }}
