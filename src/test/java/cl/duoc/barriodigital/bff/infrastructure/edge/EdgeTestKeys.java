package cl.duoc.barriodigital.bff.infrastructure.edge;

import java.security.KeyPairGenerator;
import java.util.Base64;

/** Claves RSA PKCS8 en base64 para probar la rotación sin tocar archivos. */
final class EdgeTestKeys {

    private EdgeTestKeys() {
    }

    static String newKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
    }

    static EdgeProperties props(String signingKeys) {
        EdgeProperties props = new EdgeProperties();
        props.setSigningKeys(signingKeys);
        return props;
    }
}