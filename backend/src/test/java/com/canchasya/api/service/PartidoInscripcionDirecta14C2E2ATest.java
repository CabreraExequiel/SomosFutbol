package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoInscripcionDirecta14C2E2ATest {
    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;
    private PartidoInscripcionService servicio;
    private PartidoAbierto partido;
    private User jugador, organizador;
    private final PartidoInscripcionRequest datos = new PartidoInscripcionRequest(PosicionJugador.DEFENSOR);

    @BeforeEach void preparar() {
        partidos = mock(PartidoAbiertoRepository.class);
        participantes = mock(PartidoParticipanteRepository.class);
        eventos = mock(PartidoEventoRepository.class);
        usuarios = mock(UserRepository.class);
        jugador = new User(); jugador.setId(4L);
        organizador = new User(); organizador.setId(1L);
        partido = new PartidoAbierto(); partido.setId(6L); partido.setOrganizador(organizador);
        partido.setFecha(LocalDate.of(2026,12,15)); partido.setHoraInicio(LocalTime.of(20,0));
        partido.setCuposTotales(10); partido.setVersion(3L);
        partido.setTipoInscripcion(TipoInscripcionPartido.DIRECTA);
        when(usuarios.findById(4L)).thenReturn(Optional.of(jugador));
        when(partidos.findByIdForUpdate(6L)).thenReturn(Optional.of(partido));
        when(participantes.findByPartido_IdAndUsuario_Id(6L,4L)).thenReturn(Optional.empty());
        when(participantes.countByPartido_IdAndEstado(6L,EstadoParticipante.ACEPTADO)).thenReturn(1L);
        when(participantes.saveAndFlush(any(PartidoParticipante.class))).thenAnswer(i -> {
            PartidoParticipante p = i.getArgument(0); if(p.getId()==null) p.setId(9L); return p;
        });
        when(partidos.saveAndFlush(any(PartidoAbierto.class))).thenAnswer(i -> i.getArgument(0));
        servicio = new PartidoInscripcionService(partidos, participantes, eventos, usuarios,
            Clock.fixed(Instant.parse("2026-12-07T15:00:00Z"),ZoneId.of("America/Argentina/Buenos_Aires")));
    }
    private void rechazo(User u, Long id, PartidoInscripcionRequest d, HttpStatus estado) {
        assertEquals(estado, assertThrows(ApiException.class, () -> servicio.inscribir(u,id,d)).getStatus());
        verify(participantes,never()).saveAndFlush(any());
        verify(partidos,never()).saveAndFlush(any());
        verifyNoInteractions(eventos);
    }
    @Test void directaAceptada() {
        var r = servicio.inscribir(jugador,6L,datos);
        assertEquals(9L,r.participanteId()); assertEquals(EstadoParticipante.ACEPTADO,r.estado());
        assertEquals(2L,r.jugadoresAceptados()); assertEquals(8L,r.cuposDisponibles());
        assertFalse(r.reinscripcion()); assertEquals(EstadoPartido.ABIERTO,r.estadoPartido());
        var captor = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos).saveAndFlush(captor.capture());
        assertEquals(TipoEventoPartido.PARTICIPANTE_ACEPTADO,captor.getValue().getTipoEvento());
        assertSame(jugador,captor.getValue().getUsuarioAfectado());
        assertSame(jugador,captor.getValue().getActor());
        var orden = inOrder(partidos,participantes,eventos);
        orden.verify(partidos).findByIdForUpdate(6L);
        orden.verify(participantes).findByPartido_IdAndUsuario_Id(6L,4L);
        orden.verify(participantes).countByPartido_IdAndEstado(6L,EstadoParticipante.ACEPTADO);
        orden.verify(participantes).saveAndFlush(any());
        orden.verify(partidos).saveAndFlush(partido);
        orden.verify(eventos).saveAndFlush(any());
    }
    @Test void ultimoCupoCompleta() {
        when(participantes.countByPartido_IdAndEstado(6L,EstadoParticipante.ACEPTADO)).thenReturn(9L);
        var r=servicio.inscribir(jugador,6L,datos);
        assertEquals(EstadoPartido.COMPLETO,r.estadoPartido()); assertEquals(0L,r.cuposDisponibles());
        var c=ArgumentCaptor.forClass(PartidoEvento.class); verify(eventos,times(2)).saveAndFlush(c.capture());
        assertEquals(TipoEventoPartido.PARTIDO_COMPLETO,c.getAllValues().get(1).getTipoEvento());
    }
    private PartidoParticipante anterior(EstadoParticipante estado) {
        var p=new PartidoParticipante(); p.setId(77L); p.setEstado(estado);
        p.setPartido(partido); p.setUsuario(jugador);
        when(participantes.findByPartido_IdAndUsuario_Id(6L,4L)).thenReturn(Optional.of(p)); return p;
    }
    @Test void retiroReutilizaFila() { anterior(EstadoParticipante.RETIRADO); var r=servicio.inscribir(jugador,6L,datos); assertTrue(r.reinscripcion()); assertEquals(77L,r.participanteId()); }
    @Test void aceptadoDuplicado() { anterior(EstadoParticipante.ACEPTADO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void pendienteDuplicado() { anterior(EstadoParticipante.PENDIENTE); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void rechazadoNoReingresa() { anterior(EstadoParticipante.RECHAZADO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void expulsadoNoReingresa() { anterior(EstadoParticipante.EXPULSADO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void sinSesion() { rechazo(null,6L,datos,HttpStatus.UNAUTHORIZED); }
    @Test void suspendido() { jugador.setSuspendido(true); rechazo(jugador,6L,datos,HttpStatus.FORBIDDEN); }
    @Test void organizadorSuspendido() { organizador.setSuspendido(true); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void idInvalido() { rechazo(jugador,0L,datos,HttpStatus.BAD_REQUEST); }
    @Test void posicionNula() { rechazo(jugador,6L,new PartidoInscripcionRequest(null),HttpStatus.BAD_REQUEST); }
    @Test void inexistente() { rechazo(jugador,99L,datos,HttpStatus.NOT_FOUND); }
    @Test void propioPartido() { partido.setOrganizador(jugador); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void cancelado() { partido.setEstado(EstadoPartido.CANCELADO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void completo() { partido.setEstado(EstadoPartido.COMPLETO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void iniciado() { partido.setEstado(EstadoPartido.EN_CURSO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void finalizado() { partido.setEstado(EstadoPartido.FINALIZADO); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void fechaPasada() { partido.setFecha(LocalDate.of(2026,12,6)); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void horaExactaDeInicio() { partido.setFecha(LocalDate.of(2026,12,7)); partido.setHoraInicio(LocalTime.NOON); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void modalidadInvalida() { partido.setTipoInscripcion(null); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void sinCuposAunqueAbierto() { when(participantes.countByPartido_IdAndEstado(6L,EstadoParticipante.ACEPTADO)).thenReturn(10L); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
    @Test void reservaVinculada() { partido.setReserva(new Reserva()); rechazo(jugador,6L,datos,HttpStatus.CONFLICT); }
}
