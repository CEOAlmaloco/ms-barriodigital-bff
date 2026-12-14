package cl.duoc.barriodigital.bff.infrastructure.edge;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Agrega {@code Authorization: Bearer <identidad firmada>} a toda llamada hacia un servicio interno.
 * Va después de los interceptores que completan los headers de identidad, para firmarlos ya finales.
 */
public final class ServiceTokenInterceptor implements ClientHttpRequestInterceptor {

    private final ServiceTokenIssuer issuer;
    private final String audience;

    public ServiceTokenInterceptor(ServiceTokenIssuer issuer, String audience) {
        this.issuer = issuer;
        this.audience = audience;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + issuer.issue(audience, request.getHeaders()));
        return execution.execute(request, body);
    }
}