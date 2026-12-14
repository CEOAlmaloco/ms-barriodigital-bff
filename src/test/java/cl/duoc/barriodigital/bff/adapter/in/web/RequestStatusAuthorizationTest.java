package cl.duoc.barriodigital.bff.adapter.in.web;

import cl.duoc.barriodigital.bff.application.usecase.RequestsProxyService;
import cl.duoc.barriodigital.bff.application.usecase.CatalogProxyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * EP1.5-06: PUT /status — Funcionario 200; Vecino/Admin 403; sin token 401.
 */
@SpringBootTest(properties = "barriodigital.security.jwt.entra-decoder=false")
@AutoConfigureMockMvc
@Import(RequestStatusAuthorizationTest.TestJwtDecoderConfig.class)
class RequestStatusAuthorizationTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    RequestsProxyService requestsProxyService;

    @MockitoBean
    CatalogProxyService catalogProxyService;

    @Test
    void funcionarioCambiaEstado200() throws Exception {
        when(requestsProxyService.getById("id-1", "func-1", "Funcionario"))
                .thenReturn(ResponseEntity.ok(Map.of(
                        "id", "id-1", "procedureType", "bache", "assigneeId", "func-1")));
        when(catalogProxyService.reserve("bache")).thenReturn(org.springframework.http.HttpStatus.OK);
        when(requestsProxyService.updateStatusForAdmission(eq("id-1"), anyMap(), any(), any()))
                .thenReturn(new RequestsProxyService.StatusChangeResult(
                        ResponseEntity.ok(Map.of("id", "id-1", "status", "ADMITIDO")), true));

        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ADMITIDO"));

        verify(requestsProxyService).updateStatusForAdmission(eq("id-1"), anyMap(), eq("func-1"), eq("Funcionario"));
    }

    @Test
    void vecinoResponde403SinLlamarARequests() throws Exception {
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(requestsProxyService, never()).updateStatus(anyString(), anyMap(), any(), any());
        org.mockito.Mockito.verifyNoInteractions(catalogProxyService);
    }

    @Test
    void adminSinMotivoResponde400SinReservar() throws Exception {
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "admin-1").claim("roles", List.of("Admin")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Admin"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        cl.duoc.barriodigital.bff.application.usecase.RequestStatusOrchestrationService.MSG_ADMIN_INTERVENTION));

        verify(requestsProxyService, never()).getById(anyString(), any(), any());
        org.mockito.Mockito.verifyNoInteractions(catalogProxyService);
    }

    @Test
    void adminConMotivoAdmite200() throws Exception {
        when(requestsProxyService.getById("id-1", "admin-1", "Admin"))
                .thenReturn(ResponseEntity.ok(Map.of("id", "id-1", "procedureType", "bache")));
        when(catalogProxyService.reserve("bache")).thenReturn(org.springframework.http.HttpStatus.OK);
        when(requestsProxyService.updateStatusForAdmission(eq("id-1"), anyMap(), any(), any()))
                .thenReturn(new RequestsProxyService.StatusChangeResult(
                        ResponseEntity.ok(Map.of("id", "id-1", "status", "ADMITIDO")), true));

        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\",\"interventionReason\":\"Prioridad\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "admin-1").claim("roles", List.of("Admin")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Admin"))))
                .andExpect(status().isOk());

        verify(catalogProxyService).reserve("bache");
    }

    @Test
    void sinRolResponde403() throws Exception {
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "x").claim("roles", List.of()))
                                .authorities()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(
                        cl.duoc.barriodigital.bff.infrastructure.config.BarrioRoleGateFilter.MSG_NO_ROLE));
        org.mockito.Mockito.verifyNoInteractions(requestsProxyService, catalogProxyService);
    }

    @Test
    void conMasDeUnRolResponde403() throws Exception {
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "x").claim("roles", List.of("Admin", "Funcionario")))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_Admin"),
                                        new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(
                        cl.duoc.barriodigital.bff.infrastructure.config.BarrioRoleGateFilter.MSG_MULTI_ROLE));
        org.mockito.Mockito.verifyNoInteractions(requestsProxyService, catalogProxyService);
    }

    @Test
    void sinTokenResponde401() throws Exception {
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ADMITIDO\"}"))
                .andExpect(status().isUnauthorized());
        org.mockito.Mockito.verifyNoInteractions(requestsProxyService, catalogProxyService);
    }

    @Test
    void vecinoPuedeComentar() throws Exception {
        when(requestsProxyService.comment(eq("id-1"), anyMap(), eq("vec-1"), eq("Vecino"), any()))
                .thenReturn(ResponseEntity.status(201).body(Map.of("events", List.of())));

        mockMvc.perform(post("/api/requests/id-1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hola\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "vec-1").claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isCreated());
    }

    @Test
    void funcionarioNoPuedeComentar() throws Exception {
        mockMvc.perform(post("/api/requests/id-1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hola\"}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isForbidden());
        verify(requestsProxyService, never()).comment(anyString(), anyMap(), any(), any(), any());
    }

    @Test
    void exportYPreferenciasAceptanLosCuatroRoles() throws Exception {
        when(requestsProxyService.export(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                eq("aud-1"), eq("Auditor")))
                .thenReturn(ResponseEntity.ok(new byte[]{1}));
        when(requestsProxyService.getNotificationPreferences("aud-1", "Auditor"))
                .thenReturn(ResponseEntity.ok(Map.of("emailEnabled", true)));

        mockMvc.perform(get("/api/requests/export")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "aud-1").claim("roles", List.of("Auditor")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Auditor"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/requests/me/notification-preferences")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "aud-1").claim("roles", List.of("Auditor")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Auditor"))))
                .andExpect(status().isOk());
    }

    @Test
    void vecinoPuedeCancelarYCalificar() throws Exception {
        when(requestsProxyService.cancel(eq("id-1"), eq("vec-1"), eq("Vecino"), any()))
                .thenReturn(ResponseEntity.ok(Map.of("id", "id-1", "status", "CANCELADO")));
        when(requestsProxyService.rate(eq("id-1"), anyMap(), eq("vec-1"), eq("Vecino"), any()))
                .thenReturn(ResponseEntity.ok(Map.of("id", "id-1", "satisfactionScore", 5)));

        mockMvc.perform(post("/api/requests/id-1/cancel")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "vec-1").claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/requests/id-1/rating")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":5}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "vec-1").claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isOk());
    }

    @Test
    void funcionarioNoPuedeCancelarNiCalificar() throws Exception {
        mockMvc.perform(post("/api/requests/id-1/cancel")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/requests/id-1/rating")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":5}")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isForbidden());
        verify(requestsProxyService, never()).cancel(anyString(), any(), any(), any());
        verify(requestsProxyService, never()).rate(anyString(), anyMap(), any(), any(), any());
    }

    @Test
    void duplicadosAltaSoloVecinoYDeTramiteSoloStaff() throws Exception {
        when(requestsProxyService.duplicatesForNew(any(), any(), any(), any(), eq("vec-1"), eq("Vecino")))
                .thenReturn(ResponseEntity.ok(List.of()));
        when(requestsProxyService.duplicatesForRequest("id-1", "func-1", "Funcionario"))
                .thenReturn(ResponseEntity.ok(List.of()));

        mockMvc.perform(get("/api/requests/duplicates").param("procedureType", "bache").param("sector", "ralco")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "vec-1").claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/requests/duplicates").param("procedureType", "bache")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/requests/id-1/duplicates")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "func-1").claim("roles", List.of("Funcionario")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Funcionario"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/requests/id-1/duplicates")
                        .with(jwt()
                                .jwt(j -> j.claim("oid", "vec-1").claim("roles", List.of("Vecino")))
                                .authorities(new SimpleGrantedAuthority("ROLE_Vecino"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void propagaElRolSingularQueAceptoElConverter() throws Exception {
        when(requestsProxyService.getById("id-1", "func-1", "Funcionario"))
                .thenReturn(ResponseEntity.ok(Map.of(
                        "id", "id-1", "procedureType", "bache", "assigneeId", "func-1")));
        when(catalogProxyService.reserve("bache")).thenReturn(org.springframework.http.HttpStatus.CONFLICT);
        mockMvc.perform(put("/api/requests/id-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\" ADMITIDO \"}")
                        .header("Authorization", "Bearer singular-funcionario"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTA_EXHAUSTED"))
                .andExpect(jsonPath("$.message").value("No queda cupo disponible para este tipo de trámite."));
        verify(requestsProxyService).getById("id-1", "func-1", "Funcionario");
    }

    @TestConfiguration
    static class TestJwtDecoderConfig {
        @Bean
        @Primary
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject("test")
                    .claim(token.equals("singular-funcionario") ? "role" : "roles",
                            token.equals("singular-funcionario") ? "ROLE_Funcionario" : List.of("Vecino"))
                    .claim("oid", "func-1")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(3600))
                    .build();
        }
    }
}
