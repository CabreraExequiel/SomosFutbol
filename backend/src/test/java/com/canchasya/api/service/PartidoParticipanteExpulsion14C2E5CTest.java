package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.*;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PartidoParticipanteExpulsion14C2E5CTest {
    private final PartidoAbiertoRepository partidos = mock(PartidoAbiertoRepository.class);
    private final PartidoParticipanteRepository participantes = mock(PartidoParticipanteRepository.class);
    private final PartidoEventoRepository eventos = mock(PartidoEventoRepository.class);
    private final UserRepository usuarios = mock(UserRepository.class);
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private final PartidoParticipanteExpulsionService servicio = new PartidoParticipanteExpulsionService(partidos, participantes, eventos, usuarios, reloj);
    private final User jugador = mock(User.class);
    private final User organizador = mock(User.class);
    private final PartidoAbierto partido = new PartidoAbierto();
    private final PartidoParticipante participante = new PartidoParticipante();
    private int otrosAceptados = 1;

    @BeforeEach void preparar() {
        when(jugador.getId()).thenReturn(2L);
        when(jugador.isEnabled()).thenReturn(true);
        when(organizador.getId()).thenReturn(1L);
        when(organizador.isEnabled()).thenReturn(true);
        partido.setId(10L);
        partido.setOrganizador(organizador);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setFecha(LocalDate.now(reloj).plusDays(1));
        partido.setHoraInicio(LocalTime.NOON);
        partido.setCuposTotales(4);
        partido.setVersion(5L);
        partido.setUpdatedAt(LocalDateTime.of(2026, 12, 12, 12, 0));
        participante.setId(20L);
        participante.setPartido(partido);
        participante.setUsuario(jugador);
        participante.setEstado(EstadoParticipante.ACEPTADO);
        participante.setPosicionPreferida(PosicionJugador.DEFENSOR);
        when(usuarios.findById(1L)).thenReturn(Optional.of(organizador));
        when(usuarios.findById(2L)).thenReturn(Optional.of(jugador));
        when(partidos.findByIdForUpdate(10L)).thenReturn(Optional.of(partido));
        when(participantes.findById(20L)).thenReturn(Optional.of(participante));
        when(participantes.countByPartido_IdAndEstado(10L, EstadoParticipante.ACEPTADO))
            .thenAnswer(i -> (long) otrosAceptados + (participante.getEstado() == EstadoParticipante.ACEPTADO ? 1 : 0));
        when(participantes.countByPartido_IdAndEstado(10L, EstadoParticipante.PENDIENTE))
            .thenAnswer(i -> participante.getEstado() == EstadoParticipante.PENDIENTE ? 1L : 0L);
        when(participantes.saveAndFlush(any(PartidoParticipante.class))).thenAnswer(i -> i.getArgument(0));
        // El mock simula el incremento de version; la prueba JPA posterior debe verificarlo realmente.
        when(partidos.saveAndFlush(any(PartidoAbierto.class))).thenAnswer(i -> {
            PartidoAbierto p = i.getArgument(0); p.setVersion(p.getVersion() + 1); return p;
        });
    }
    @Test void expulsionLiberaCupoYRegistraActorYAfectado() {
        var r = servicio.expulsar(organizador, 10L, 20L);
        assertEquals(EstadoParticipante.EXPULSADO, r.estado());
        assertEquals(1L, r.jugadoresAceptados()); assertEquals(3L, r.cuposDisponibles());
        assertEquals(6L, r.version().longValue()); assertEquals(20L, r.participanteId().longValue());
        assertEquals(PosicionJugador.DEFENSOR, r.posicionPreferida());
        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido());
        var cap = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos).saveAndFlush(cap.capture());
        assertEquals(TipoEventoPartido.PARTICIPANTE_EXPULSADO, cap.getValue().getTipoEvento());
        assertSame(organizador, cap.getValue().getActor()); assertSame(jugador, cap.getValue().getUsuarioAfectado());
        verify(participantes).saveAndFlush(participante); verify(partidos).saveAndFlush(partido);
    }
    @Test void expulsionCompletoReabreYRegistraDosEventos() {
        partido.setEstado(EstadoPartido.COMPLETO); otrosAceptados = 3;
        var r = servicio.expulsar(organizador, 10L, 20L);
        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido()); assertEquals(1L, r.cuposDisponibles());
        var cap = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos, times(2)).saveAndFlush(cap.capture());
        assertEquals(TipoEventoPartido.PARTICIPANTE_EXPULSADO, cap.getAllValues().get(0).getTipoEvento());
        assertEquals(TipoEventoPartido.PARTIDO_REABIERTO, cap.getAllValues().get(1).getTipoEvento());
        assertNull(cap.getAllValues().get(1).getUsuarioAfectado());
    }
    @Test void expulsionDirecta() {
        partido.setTipoInscripcion(TipoInscripcionPartido.DIRECTA);
        assertEquals(EstadoParticipante.EXPULSADO, servicio.expulsar(organizador, 10L, 20L).estado());
    }
    @Test void expulsionJugadorSuspendido() {
        when(jugador.isEnabled()).thenReturn(false);
        assertEquals(EstadoParticipante.EXPULSADO, servicio.expulsar(organizador, 10L, 20L).estado());
    }
    @Test void duplicadoNoEscribeOtraVez() {
        servicio.expulsar(organizador, 10L, 20L);
        assertThrows(ApiException.class, () -> servicio.expulsar(organizador, 10L, 20L));
        verify(eventos).saveAndFlush(any(PartidoEvento.class)); verify(partidos).saveAndFlush(partido);
        verify(participantes).saveAndFlush(participante); assertEquals(6L, partido.getVersion().longValue());
    }
    @Test void pendienteSeRechazaNoSeExpulsa() { participante.setEstado(EstadoParticipante.PENDIENTE); denegado(); }
    @Test void rechazadoNoSeExpulsa() { participante.setEstado(EstadoParticipante.RECHAZADO); denegado(); }
    @Test void retiradoNoSeExpulsa() { participante.setEstado(EstadoParticipante.RETIRADO); denegado(); }
    @Test void expulsadoNoSeExpulsa() { participante.setEstado(EstadoParticipante.EXPULSADO); denegado(); }
    @Test void sinAutenticacion() { assertThrows(ApiException.class, () -> servicio.expulsar(null, 10L, 20L)); sinEscrituras(); }
    @Test void actorInexistente() { when(usuarios.findById(1L)).thenReturn(Optional.empty()); denegado(); }
    @Test void organizadorSuspendido() { when(organizador.isEnabled()).thenReturn(false); denegado(); }
    @Test void jugadorNoPuedeExpulsar() { assertThrows(ApiException.class, () -> servicio.expulsar(jugador, 10L, 20L)); sinEscrituras(); verify(participantes, never()).findById(anyLong()); }
    @Test void organizadorNoPuedeExpulsarse() { participante.setUsuario(organizador); denegado(); }
    @Test void partidoCancelado() { partido.setEstado(EstadoPartido.CANCELADO); denegado(); }
    @Test void partidoEnCurso() { partido.setEstado(EstadoPartido.EN_CURSO); denegado(); }
    @Test void partidoFinalizado() { partido.setEstado(EstadoPartido.FINALIZADO); denegado(); }
    @Test void horaDeInicioAlcanzada() { partido.setFecha(LocalDate.now(reloj)); partido.setHoraInicio(LocalTime.now(reloj)); denegado(); }
    @Test void sinParticipacion() { when(participantes.findById(20L)).thenReturn(Optional.empty()); denegado(); }
    @Test void noExpulsaDeOtroPartido() { PartidoAbierto otro = new PartidoAbierto(); otro.setId(11L); participante.setPartido(otro); denegado(); }
    @Test void partidoInexistente() { when(partidos.findByIdForUpdate(10L)).thenReturn(Optional.empty()); denegado(); }
    @Test void idPartidoInvalido() { assertThrows(ApiException.class, () -> servicio.expulsar(organizador, 0L, 20L)); sinEscrituras(); }
    @Test void idParticipanteInvalido() { assertThrows(ApiException.class, () -> servicio.expulsar(organizador, 10L, null)); sinEscrituras(); }
    @Test void partidoVinculadoReserva() { partido.setReserva(mock(Reserva.class)); denegado(); }
    @Test void completoInconsistente() { partido.setEstado(EstadoPartido.COMPLETO); denegado(); }
    @Test void abiertoSinCuposInconsistente() { otrosAceptados = 3; denegado(); }
    @Test void bloqueoAntesDeLeerParticipante() {
        servicio.expulsar(organizador, 10L, 20L);
        var orden = inOrder(partidos, participantes);
        orden.verify(partidos).findByIdForUpdate(10L);
        orden.verify(participantes).findById(20L);
    }
    private void denegado() { assertThrows(ApiException.class, () -> servicio.expulsar(organizador, 10L, 20L)); sinEscrituras(); }
    private void sinEscrituras() {
        verify(participantes, never()).saveAndFlush(any(PartidoParticipante.class));
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verifyNoInteractions(eventos);
    }
}
