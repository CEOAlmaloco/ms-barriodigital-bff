package cl.duoc.barriodigital.bff.infrastructure.edge;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Claves con las que el BFF firma la identidad interna. La primera firma; todas se publican en el JWKS.
 * Rotar es anteponer una clave nueva: los servicios la descubren por su {@code kid} y los tokens firmados con la
 * anterior siguen verificándose hasta que expiran. Si hay archivo de claves, se relee solo al cambiar, sin reiniciar.
 */
@Component
public class SigningKeyRing {

    private static final Logger LOG = LoggerFactory.getLogger(SigningKeyRing.class);
    private static final Duration CHECK_EVERY = Duration.ofSeconds(5);

    /** Clave RSA lista para firmar y su versión pública. */
    public record Entry(String kid, RSAPrivateCrtKey privateKey, RSAPublicKey publicKey) {
    }

    private final Path file;
    private final long checkEveryMillis;
    private volatile List<Entry> entries;
    private volatile FileTime loadedModifiedAt;
    private volatile long lastCheck;

    @Autowired
    public SigningKeyRing(EdgeProperties properties) {
        this(properties, CHECK_EVERY);
    }

    SigningKeyRing(EdgeProperties properties, Duration checkEvery) {
        this.file = properties.getSigningKeysFile().isBlank() ? null : Path.of(properties.getSigningKeysFile());
        this.checkEveryMillis = checkEvery.toMillis();
        List<Entry> loaded = List.of();
        if (file != null && Files.isRegularFile(file)) {
            loaded = readFile();
        }
        if (loaded.isEmpty()) {
            loaded = parse(properties.getSigningKeys());
        }
        if (loaded.isEmpty()) {
            LOG.warn("barriodigital.edge.signing-keys vacío: se genera una clave efímera. Solo para desarrollo.");
            loaded = List.of(generate());
        }
        this.entries = loaded;
    }

    /** Clave que firma los tokens nuevos. */
    public Entry active() {
        reloadIfChanged();
        return entries.get(0);
    }

    /** JWKS público con todas las claves vigentes. */
    public Map<String, Object> jwks() {
        reloadIfChanged();
        List<JWK> keys = new ArrayList<>();
        for (Entry entry : entries) {
            keys.add(new RSAKey.Builder(entry.publicKey())
                    .keyID(entry.kid())
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .build());
        }
        return new JWKSet(keys).toJSONObject(true);
    }

    private void reloadIfChanged() {
        if (file == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastCheck < checkEveryMillis) {
            return;
        }
        lastCheck = now;
        try {
            FileTime modifiedAt = Files.getLastModifiedTime(file);
            if (!modifiedAt.equals(loadedModifiedAt)) {
                List<Entry> loaded = readFile();
                if (!loaded.isEmpty()) {
                    entries = loaded;
                    LOG.info("Claves de firma recargadas ({} vigentes)", loaded.size());
                }
            }
        } catch (IOException | RuntimeException ex) {
            LOG.warn("No se pudo recargar el archivo de claves; se conservan las anteriores: {}", ex.getMessage());
        }
    }

    private List<Entry> readFile() {
        try {
            FileTime modifiedAt = Files.getLastModifiedTime(file);
            List<Entry> loaded = parse(Files.readString(file, StandardCharsets.UTF_8));
            loadedModifiedAt = modifiedAt;
            return loaded;
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer " + file, ex);
        }
    }

    private static List<Entry> parse(String configured) {
        List<Entry> loaded = new ArrayList<>();
        if (configured != null && !configured.isBlank()) {
            for (String part : configured.split(",")) {
                if (!part.isBlank()) {
                    loaded.add(fromPkcs8(part.trim()));
                }
            }
        }
        return List.copyOf(loaded);
    }

    private static Entry fromPkcs8(String base64) {
        try {
            byte[] der = Base64.getMimeDecoder().decode(base64);
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) factory.generatePrivate(new PKCS8EncodedKeySpec(der));
            RSAPublicKey publicKey = (RSAPublicKey) factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
            return new Entry(kid(publicKey), privateKey, publicKey);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "barriodigital.edge.signing-keys: cada clave debe ser RSA PKCS8 en DER codificada en base64", ex);
        }
    }

    private static Entry generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
            return new Entry(kid(publicKey), (RSAPrivateCrtKey) pair.getPrivate(), publicKey);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar la clave de firma", ex);
        }
    }

    /** Identificador estable derivado del módulo: la misma clave siempre tiene el mismo kid. */
    static String kid(RSAPublicKey key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getModulus().toByteArray());
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}