package com.canchasya.api.service;

import com.canchasya.api.controller.MiInscripcionPartidoController;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class MiInscripcionPartido14C2E7C1Test {
    private final PartidoAbiertoRepository partidos = mock(PartidoAbiertoRepository.class);
    private final PartidoParticipanteRepository participantes = mock(PartidoParticipanteRepository.class);
    private final UserRepository usuarios = mock(UserRepository.class);
    private final User actor = mock(User.class);
    private final User organizador = mock(User.class);
    private final PartidoAbierto partido = new PartidoAbierto();
    private final PartidoParticipante propio = new PartidoParticipante();
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-14T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private final MiInscripcionPartidoService servicio = new MiInscripcionPartidoService(partidos, participantes, usuarios, reloj);

    @BeforeEach void preparar() {
        when(actor.getId()).thenReturn(2L);
        when(actor.isEnabled()).thenReturn(true);
        when(organizador.getId()).thenReturn(1L);
        when(organizador.isEnabled()).thenReturn(true);
        partido.setId(10L); partido.setOrganizador(organizador); partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setFecha(LocalDate.now(reloj).plusDays(1)); partido.setHoraInicio(LocalTime.NOON);
        partido.setCuposTotales(4); partido.setVersion(5L);
        propio.setId(20L); propio.setPartido(partido); propio.setUsuario(actor);
        propio.setPosicionPreferida(PosicionJugador.DEFENSOR);
        when(usuarios.findById(2L)).thenReturn(Optional.of(actor));
        when(partidos.findById(10L)).thenReturn(Optional.of(partido));
        when(participantes.findByPartido_IdAndUsuario_Id(10L, 2L)).thenReturn(Optional.empty());
        when(participantes.countByPartido_IdAndEstado(10L, EstadoParticipante.ACEPTADO)).thenReturn(1L);
    }
    private void estado(EstadoParticipante estado) {
        propio.setEstado(estado);
        when(participantes.findByPartido_IdAndUsuario_Id(10L, 2L)).thenReturn(Optional.of(propio));
    }
    @AfterEach void sinEscrituras() {
        verify(partidos, never()).findByIdForUpdate(anyLong());
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verify(participantes, never()).saveAndFlush(any(PartidoParticipante.class));
        verify(partidos, never()).save(any(PartidoAbierto.class));
        verify(participantes, never()).save(any(PartidoParticipante.class));
    }
    @Test void sinInscripcion() {
        var r = servicio.consultar(actor, 10L);
        assertNull(r.estado()); assertNull(r.participanteId()); assertNull(r.posicionPreferida());
        assertTrue(r.puedeInscribirse()); assertFalse(r.puedeRetirarse());
        assertEquals(3L, r.cuposDisponibles()); assertEquals(5L, r.version()); assertEquals(2L, r.usuarioId());
        verify(participantes).findByPartido_IdAndUsuario_Id(10L, 2L);
    }
    @Test void pendiente() { estado(EstadoParticipante.PENDIENTE); var r = servicio.consultar(actor,10L); assertEquals(EstadoParticipante.PENDIENTE,r.estado()); assertFalse(r.puedeInscribirse()); assertTrue(r.puedeRetirarse()); assertEquals(20L,r.participanteId()); }
    @Test void aceptadoCompleto() { estado(EstadoParticipante.ACEPTADO); partido.setEstado(EstadoPartido.COMPLETO); when(participantes.countByPartido_IdAndEstado(10L,EstadoParticipante.ACEPTADO)).thenReturn(4L); var r=servicio.consultar(actor,10L); assertFalse(r.puedeInscribirse()); assertTrue(r.puedeRetirarse()); assertEquals(0L,r.cuposDisponibles()); }
    @Test void rechazado() { estado(EstadoParticipante.RECHAZADO); var r=servicio.consultar(actor,10L); assertFalse(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); }
    @Test void retirado() { estado(EstadoParticipante.RETIRADO); var r=servicio.consultar(actor,10L); assertTrue(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); }
    @Test void expulsado() { estado(EstadoParticipante.EXPULSADO); var r=servicio.consultar(actor,10L); assertFalse(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); }
    @Test void organizador() { partido.setOrganizador(actor); var r=servicio.consultar(actor,10L); assertTrue(r.organizador()); assertFalse(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); }
    @Test void sinSesion() { assertEquals(HttpStatus.UNAUTHORIZED,assertThrows(ApiException.class,()->servicio.consultar(null,10L)).getStatus()); verifyNoInteractions(partidos,participantes,usuarios); }
    @Test void actorSuspendido() { when(actor.isEnabled()).thenReturn(false); assertEquals(HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->servicio.consultar(actor,10L)).getStatus()); verifyNoInteractions(partidos,participantes); }
    @Test void idInvalido() { assertEquals(HttpStatus.BAD_REQUEST,assertThrows(ApiException.class,()->servicio.consultar(actor,0L)).getStatus()); verifyNoInteractions(partidos,participantes); }
    @Test void inexistente() { when(partidos.findById(10L)).thenReturn(Optional.empty()); assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->servicio.consultar(actor,10L)).getStatus()); verifyNoInteractions(participantes); }
    @Test void canceladoAjeno() { partido.setEstado(EstadoPartido.CANCELADO); assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->servicio.consultar(actor,10L)).getStatus()); }
    @Test void canceladoPropio() { estado(EstadoParticipante.ACEPTADO); partido.setEstado(EstadoPartido.CANCELADO); var r=servicio.consultar(actor,10L); assertFalse(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); assertEquals(EstadoParticipante.ACEPTADO,r.estado()); }
    @Test void reservaVinculada() { partido.setReserva(mock(Reserva.class)); estado(EstadoParticipante.PENDIENTE); var r=servicio.consultar(actor,10L); assertFalse(r.puedeInscribirse()); assertFalse(r.puedeRetirarse()); }
    @Test void participanteAjeno() { estado(EstadoParticipante.ACEPTADO); propio.setUsuario(organizador); assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->servicio.consultar(actor,10L)).getStatus()); }
    @Test void controladorNoCache() { var r=new MiInscripcionPartidoController(servicio).consultar(actor,10L); assertEquals(HttpStatus.OK,r.getStatusCode()); assertEquals("no-store",r.getHeaders().getCacheControl()); assertNotNull(r.getBody()); assertEquals(2L,r.getBody().usuarioId()); }
}
