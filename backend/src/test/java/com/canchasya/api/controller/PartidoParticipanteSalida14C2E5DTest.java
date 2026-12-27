package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.service.PartidoParticipanteRetiroService;
import com.canchasya.api.service.PartidoParticipanteExpulsionService;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// MVC aislado: usa el resolver real de principal, sin filtros JWT ni BD.
// El servicio conserva la responsabilidad de validar permisos y estados.
class PartidoParticipanteSalida14C2E5DTest {
    private final PartidoParticipanteRetiroService retiro = mock(PartidoParticipanteRetiroService.class);
    private final PartidoParticipanteExpulsionService expulsion = mock(PartidoParticipanteExpulsionService.class);
    private final PartidoParticipanteSalidaController controlador = new PartidoParticipanteSalidaController(retiro, expulsion);
    private final User actor = mock(User.class);
    private MockMvc mvc;
    private static final String RETIRAR = "/api/partidos/10/inscripcion/retirar";
    private static final String EXPULSAR = "/api/partidos/10/participantes/20/expulsar";

    @BeforeEach void preparar() {
        SecurityContextHolder.clearContext();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(actor, null, List.of()));
        mvc = MockMvcBuilders.standaloneSetup(controlador)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }
    @AfterEach void limpiar() { SecurityContextHolder.clearContext(); }

    private PartidoParticipanteGestionResponse respuesta(EstadoParticipante estado) {
        return new PartidoParticipanteGestionResponse(10L, 20L, 2L, estado,
            PosicionJugador.DEFENSOR, EstadoPartido.ABIERTO, 4, 2, 1, 2, 6L);
    }

    @Test void retiroPostDevuelveContrato() throws Exception {
        when(retiro.retirar(actor, 10L)).thenReturn(respuesta(EstadoParticipante.RETIRADO));
        mvc.perform(post(RETIRAR)).andExpect(status().isOk())
            .andExpect(jsonPath("$.partidoId").value(10))
            .andExpect(jsonPath("$.participanteId").value(20))
            .andExpect(jsonPath("$.usuarioId").value(2))
            .andExpect(jsonPath("$.estado").value("RETIRADO"))
            .andExpect(jsonPath("$.posicionPreferida").value("DEFENSOR"))
            .andExpect(jsonPath("$.estadoPartido").value("ABIERTO"))
            .andExpect(jsonPath("$.cuposTotales").value(4))
            .andExpect(jsonPath("$.jugadoresAceptados").value(2))
            .andExpect(jsonPath("$.solicitudesPendientes").value(1))
            .andExpect(jsonPath("$.cuposDisponibles").value(2))
            .andExpect(jsonPath("$.version").value(6));
        verify(retiro).retirar(actor, 10L);
        verifyNoInteractions(expulsion);
    }
    @Test void expulsionPostDevuelveContrato() throws Exception {
        when(expulsion.expulsar(actor, 10L, 20L)).thenReturn(respuesta(EstadoParticipante.EXPULSADO));
        mvc.perform(post(EXPULSAR)).andExpect(status().isOk())
            .andExpect(jsonPath("$.estado").value("EXPULSADO"))
            .andExpect(jsonPath("$.partidoId").value(10))
            .andExpect(jsonPath("$.participanteId").value(20))
            .andExpect(jsonPath("$.estadoPartido").value("ABIERTO"))
            .andExpect(jsonPath("$.cuposDisponibles").value(2));
        verify(expulsion).expulsar(actor, 10L, 20L);
        verifyNoInteractions(retiro);
    }
    @Test void retiroNoAceptaIdentidadDeQuery() throws Exception {
        when(retiro.retirar(actor, 10L)).thenReturn(respuesta(EstadoParticipante.RETIRADO));
        mvc.perform(post(RETIRAR).param("usuarioId", "99").param("partidoId", "99"))
            .andExpect(status().isOk());
        verify(retiro).retirar(actor, 10L); verifyNoMoreInteractions(retiro);
        verifyNoInteractions(expulsion);
    }
    @Test void expulsionNoAceptaIdentidadDeQuery() throws Exception {
        when(expulsion.expulsar(actor, 10L, 20L)).thenReturn(respuesta(EstadoParticipante.EXPULSADO));
        mvc.perform(post(EXPULSAR).param("usuarioId", "99").param("participanteId", "99"))
            .andExpect(status().isOk());
        verify(expulsion).expulsar(actor, 10L, 20L); verifyNoMoreInteractions(expulsion);
        verifyNoInteractions(retiro);
    }
    @Test void retiroGetNoPermitido() throws Exception {
        mvc.perform(get(RETIRAR)).andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(retiro, expulsion);
    }
    @Test void expulsionGetNoPermitido() throws Exception {
        mvc.perform(get(EXPULSAR)).andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(retiro, expulsion);
    }
    @Test void retiroIdNoNumerico() throws Exception {
        mvc.perform(post("/api/partidos/abc/inscripcion/retirar")).andExpect(status().isBadRequest());
        verifyNoInteractions(retiro, expulsion);
    }
    @Test void expulsionIdPartidoNoNumerico() throws Exception {
        mvc.perform(post("/api/partidos/abc/participantes/20/expulsar")).andExpect(status().isBadRequest());
        verifyNoInteractions(retiro, expulsion);
    }
    @Test void expulsionIdParticipanteNoNumerico() throws Exception {
        mvc.perform(post("/api/partidos/10/participantes/abc/expulsar")).andExpect(status().isBadRequest());
        verifyNoInteractions(retiro, expulsion);
    }
    @Test void retiroSinPrincipalDelegaNull() throws Exception {
        SecurityContextHolder.clearContext();
        // El mock no aplica reglas de negocio: comprobamos solo la resolucion del principal.
        mvc.perform(post(RETIRAR));
        verify(retiro).retirar(null, 10L); verifyNoInteractions(expulsion);
    }
    @Test void expulsionSinPrincipalDelegaNull() throws Exception {
        SecurityContextHolder.clearContext();
        mvc.perform(post(EXPULSAR));
        verify(expulsion).expulsar(null, 10L, 20L); verifyNoInteractions(retiro);
    }
    @Test void retiroPropagaNoAutorizado() { errorRetiro(null, HttpStatus.UNAUTHORIZED); }
    @Test void retiroPropagaProhibido() { errorRetiro(actor, HttpStatus.FORBIDDEN); }
    @Test void retiroPropagaNoEncontrado() { errorRetiro(actor, HttpStatus.NOT_FOUND); }
    @Test void retiroPropagaConflicto() { errorRetiro(actor, HttpStatus.CONFLICT); }
    @Test void expulsionPropagaNoAutorizado() { errorExpulsion(null, HttpStatus.UNAUTHORIZED); }
    @Test void expulsionPropagaProhibido() { errorExpulsion(actor, HttpStatus.FORBIDDEN); }
    @Test void expulsionPropagaNoEncontrado() { errorExpulsion(actor, HttpStatus.NOT_FOUND); }
    @Test void expulsionPropagaConflicto() { errorExpulsion(actor, HttpStatus.CONFLICT); }
    private void errorRetiro(User usuario, HttpStatus estado) {
        ApiException error = new ApiException("Prueba", estado);
        when(retiro.retirar(usuario, 10L)).thenThrow(error);
        assertSame(error, assertThrows(ApiException.class, () -> controlador.retirar(usuario, 10L)));
        verify(retiro).retirar(usuario, 10L); verifyNoInteractions(expulsion);
    }
    private void errorExpulsion(User usuario, HttpStatus estado) {
        ApiException error = new ApiException("Prueba", estado);
        when(expulsion.expulsar(usuario, 10L, 20L)).thenThrow(error);
        assertSame(error, assertThrows(ApiException.class, () -> controlador.expulsar(usuario, 10L, 20L)));
        verify(expulsion).expulsar(usuario, 10L, 20L); verifyNoInteractions(retiro);
    }
}
