package cl.duoc.barriodigital.bff.infrastructure.edge;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewaySecretFilterTest {

    private static GatewaySecretFilter filter(String secret) {
        EdgeProperties props = new EdgeProperties();
        props.setGatewaySecret(secret);
        return new GatewaySecretFilter(props);
    }

    private static int run(GatewaySecretFilter filter, MockHttpServletRequest request, MockFilterChain chain)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response.getStatus();
    }

    @Test
    void sinHeaderDelGatewayResponde403YNoLlegaAlBff() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        int status = run(filter("s3cret"), new MockHttpServletRequest("GET", "/api/requests"), chain);
        assertEquals(403, status);
        assertNull(chain.getRequest());
    }

    @Test
    void conHeaderIncorrectoResponde403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/requests");
        request.addHeader(GatewaySecretFilter.HEADER, "otro");
        MockFilterChain chain = new MockFilterChain();
        assertEquals(403, run(filter("s3cret"), request, chain));
        assertNull(chain.getRequest());
    }

    @Test
    void conHeaderCorrectoPasa() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/requests");
        request.addHeader(GatewaySecretFilter.HEADER, "s3cret");
        MockFilterChain chain = new MockFilterChain();
        assertEquals(200, run(filter("s3cret"), request, chain));
        assertNotNull(chain.getRequest());
    }

    @Test
    void healthYJwksNoExigenElHeader() throws Exception {
        for (String path : new String[] {"/actuator/health", "/actuator/health/liveness", JwksController.PATH}) {
            MockFilterChain chain = new MockFilterChain();
            assertEquals(200, run(filter("s3cret"), new MockHttpServletRequest("GET", path), chain));
            assertNotNull(chain.getRequest());
        }
    }

    @Test
    void sinSecretoConfiguradoElBffNoArranca() {
        assertThrows(IllegalStateException.class, () -> filter(""));
    }

    @Test
    void enDesarrolloSePuedeApagar() throws Exception {
        EdgeProperties props = new EdgeProperties();
        props.setGatewaySecretRequired(false);
        MockFilterChain chain = new MockFilterChain();
        assertEquals(200, run(new GatewaySecretFilter(props), new MockHttpServletRequest("GET", "/api/x"), chain));
        assertNotNull(chain.getRequest());
    }

    @Test
    void duranteUnaRotacionSeAceptanLosDosSecretos() throws Exception {
        for (String presented : new String[] {"vieja", "nueva"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/requests");
            request.addHeader(GatewaySecretFilter.HEADER, presented);
            MockFilterChain chain = new MockFilterChain();
            assertEquals(200, run(filter("vieja, nueva"), request, chain));
            assertNotNull(chain.getRequest());
        }
        MockHttpServletRequest retirada = new MockHttpServletRequest("GET", "/api/requests");
        retirada.addHeader(GatewaySecretFilter.HEADER, "retirada");
        assertEquals(403, run(filter("vieja,nueva"), retirada, new MockFilterChain()));
    }}
