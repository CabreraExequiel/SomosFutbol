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

class PartidoParticipanteRetiro14C2E5BTest {
    private final PartidoAbiertoRepository partidos = mock(PartidoAbiertoRepository.class);
    private final PartidoParticipanteRepository participantes = mock(PartidoParticipanteRepository.class);
    private final PartidoEventoRepository eventos = mock(PartidoEventoRepository.class);
    private final UserRepository usuarios = mock(UserRepository.class);
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private final PartidoParticipanteRetiroService servicio = new PartidoParticipanteRetiroService(partidos, participantes, eventos, usuarios, reloj);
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
        when(usuarios.findById(2L)).thenReturn(Optional.of(jugador));
        when(partidos.findByIdForUpdate(10L)).thenReturn(Optional.of(partido));
        when(participantes.findByPartido_IdAndUsuario_Id(10L, 2L)).thenReturn(Optional.of(participante));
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
    @Test void retiroAceptadoLiberaCupo() {
        var r = servicio.retirar(jugador, 10L);
        assertEquals(EstadoParticipante.RETIRADO, r.estado());
        assertEquals(1L, r.jugadoresAceptados()); assertEquals(3L, r.cuposDisponibles());
        assertEquals(6L, r.version().longValue()); assertEquals(20L, r.participanteId().longValue());
        assertEquals(PosicionJugador.DEFENSOR, r.posicionPreferida());
        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido());
        var cap = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos).saveAndFlush(cap.capture());
        assertEquals(TipoEventoPartido.PARTICIPANTE_RETIRADO, cap.getValue().getTipoEvento());
        assertSame(jugador, cap.getValue().getActor()); assertSame(jugador, cap.getValue().getUsuarioAfectado());
    }
    @Test void retiroCompletoReabreYRegistraDosEventos() {
        partido.setEstado(EstadoPartido.COMPLETO); otrosAceptados = 3;
        var r = servicio.retirar(jugador, 10L);
        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido()); assertEquals(1L, r.cuposDisponibles());
        var cap = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos, times(2)).saveAndFlush(cap.capture());
        assertEquals(TipoEventoPartido.PARTICIPANTE_RETIRADO, cap.getAllValues().get(0).getTipoEvento());
        assertEquals(TipoEventoPartido.PARTIDO_REABIERTO, cap.getAllValues().get(1).getTipoEvento());
        assertNull(cap.getAllValues().get(1).getUsuarioAfectado());
    }
    @Test void retiroPendienteNoLiberaCupo() {
        participante.setEstado(EstadoParticipante.PENDIENTE);
        var r = servicio.retirar(jugador, 10L);
        assertEquals(1L, r.jugadoresAceptados()); assertEquals(3L, r.cuposDisponibles());
        assertEquals(0L, r.solicitudesPendientes()); verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }
    @Test void retiroPendienteEnCompletoNoReabre() {
        participante.setEstado(EstadoParticipante.PENDIENTE); otrosAceptados = 4; partido.setEstado(EstadoPartido.COMPLETO);
        var r = servicio.retirar(jugador, 10L);
        assertEquals(EstadoPartido.COMPLETO, r.estadoPartido()); assertEquals(0L, r.cuposDisponibles());
        verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }
    @Test void retiroDirecto() {
        partido.setTipoInscripcion(TipoInscripcionPartido.DIRECTA);
        assertEquals(EstadoParticipante.RETIRADO, servicio.retirar(jugador, 10L).estado());
    }
    @Test void duplicadoNoEscribeOtraVez() {
        servicio.retirar(jugador, 10L);
        assertThrows(ApiException.class, () -> servicio.retirar(jugador, 10L));
        verify(eventos).saveAndFlush(any(PartidoEvento.class)); verify(partidos).saveAndFlush(partido);
        verify(participantes).saveAndFlush(participante);
    }
    @Test void rechazadaNoSeRetira() { participante.setEstado(EstadoParticipante.RECHAZADO); denegado(); }
    @Test void expulsadoNoSeRetira() { participante.setEstado(EstadoParticipante.EXPULSADO); denegado(); }
    @Test void sinAutenticacion() { assertThrows(ApiException.class, () -> servicio.retirar(null, 10L)); sinEscrituras(); }
    @Test void jugadorSuspendido() { when(jugador.isEnabled()).thenReturn(false); denegado(); }
    @Test void organizadorNoSeRetira() { partido.setOrganizador(jugador); denegado(); }
    @Test void partidoCancelado() { partido.setEstado(EstadoPartido.CANCELADO); denegado(); }
    @Test void partidoEnCurso() { partido.setEstado(EstadoPartido.EN_CURSO); denegado(); }
    @Test void partidoFinalizado() { partido.setEstado(EstadoPartido.FINALIZADO); denegado(); }
    @Test void horaDeInicioAlcanzada() { partido.setFecha(LocalDate.now(reloj)); partido.setHoraInicio(LocalTime.now(reloj)); denegado(); }
    @Test void sinParticipacion() { when(participantes.findByPartido_IdAndUsuario_Id(10L, 2L)).thenReturn(Optional.empty()); denegado(); }
    @Test void noRetiraParticipanteAjeno() { participante.setUsuario(organizador); denegado(); }
    @Test void noRetiraDeOtroPartido() { PartidoAbierto otro = new PartidoAbierto(); otro.setId(11L); participante.setPartido(otro); denegado(); }
    @Test void partidoInexistente() { when(partidos.findByIdForUpdate(10L)).thenReturn(Optional.empty()); denegado(); }
    @Test void idInvalido() { assertThrows(ApiException.class, () -> servicio.retirar(jugador, 0L)); sinEscrituras(); }
    @Test void partidoVinculadoReserva() { partido.setReserva(mock(Reserva.class)); denegado(); }
    @Test void organizadorSuspendido() { when(organizador.isEnabled()).thenReturn(false); denegado(); }
    @Test void completoInconsistente() { partido.setEstado(EstadoPartido.COMPLETO); denegado(); }
    @Test void bloqueoAntesDeLeerParticipante() {
        servicio.retirar(jugador, 10L);
        var orden = inOrder(partidos, participantes);
        orden.verify(partidos).findByIdForUpdate(10L);
        orden.verify(participantes).findByPartido_IdAndUsuario_Id(10L, 2L);
    }
    private void denegado() { assertThrows(ApiException.class, () -> servicio.retirar(jugador, 10L)); sinEscrituras(); }
    private void sinEscrituras() {
        verify(participantes, never()).saveAndFlush(any(PartidoParticipante.class));
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verifyNoInteractions(eventos);
    }
}
