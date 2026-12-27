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

class PartidoInscripcionAprobacion14C2E3A2Test {

    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;

    private PartidoInscripcionService servicio;
    private PartidoAbierto partido;
    private User jugador;
    private User organizador;

    private final Instant instante =
        Instant.parse("2026-12-07T15:00:00Z");

    private final PartidoInscripcionRequest datos =
        new PartidoInscripcionRequest(PosicionJugador.DEFENSOR);

    @BeforeEach
    void preparar() {

        partidos = mock(PartidoAbiertoRepository.class);
        participantes = mock(PartidoParticipanteRepository.class);
        eventos = mock(PartidoEventoRepository.class);
        usuarios = mock(UserRepository.class);

        jugador = new User();
        jugador.setId(7L);

        organizador = new User();
        organizador.setId(1L);

        partido = new PartidoAbierto();
        partido.setId(6L);
        partido.setOrganizador(organizador);
        partido.setFecha(LocalDate.of(2026,12,15));
        partido.setHoraInicio(LocalTime.of(20,0));
        partido.setHoraFin(LocalTime.of(21,0));
        partido.setCuposTotales(10);
        partido.setVersion(3L);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setUpdatedAt(LocalDateTime.of(2026,12,1,12,0));

        when(usuarios.findById(7L))
            .thenReturn(Optional.of(jugador));

        when(partidos.findByIdForUpdate(6L))
            .thenReturn(Optional.of(partido));

        when(participantes.findByPartido_IdAndUsuario_Id(6L,7L))
            .thenReturn(Optional.empty());

        when(participantes.countByPartido_IdAndEstado(
            6L,EstadoParticipante.ACEPTADO))
            .thenReturn(1L);

        when(participantes.saveAndFlush(any(PartidoParticipante.class)))
            .thenAnswer(inv -> {
                PartidoParticipante p = inv.getArgument(0);
                if (p.getId() == null) p.setId(20L);
                return p;
            });

        // Simulacion de incremento de version por JPA.
        // La persistencia real se verificara en 14C2E3B.
        when(partidos.saveAndFlush(any(PartidoAbierto.class)))
            .thenAnswer(inv -> {
                PartidoAbierto p = inv.getArgument(0);
                p.setVersion(p.getVersion() + 1L);
                return p;
            });

        servicio = new PartidoInscripcionService(
            partidos,
            participantes,
            eventos,
            usuarios,
            Clock.fixed(
                instante,
                ZoneId.of("America/Argentina/Buenos_Aires")
            )
        );
    }

    private PartidoInscripcionResponse solicitar() {
        return servicio.inscribir(jugador,6L,datos);
    }

    private PartidoParticipante anterior(EstadoParticipante estado) {

        PartidoParticipante p = new PartidoParticipante();
        p.setId(77L);
        p.setPartido(partido);
        p.setUsuario(jugador);
        p.setEstado(estado);
        p.setPosicionPreferida(PosicionJugador.ARQUERO);
        p.setCreatedAt(LocalDateTime.of(2026,12,1,12,0));

        when(participantes.findByPartido_IdAndUsuario_Id(6L,7L))
            .thenReturn(Optional.of(p));

        return p;
    }

    private void rechazo(
        User autenticado,
        Long id,
        PartidoInscripcionRequest solicitud,
        HttpStatus esperado
    ) {

        ApiException e = assertThrows(
            ApiException.class,
            () -> servicio.inscribir(autenticado,id,solicitud)
        );

        assertEquals(esperado,e.getStatus());

        verify(participantes,never()).saveAndFlush(any());
        verify(partidos,never()).saveAndFlush(any());
        verifyNoInteractions(eventos);
    }

    // 01
    @Test
    void solicitudNuevaPendiente() {

        var r = solicitar();

        assertEquals(20L,r.participanteId());
        assertEquals(6L,r.partidoId());
        assertEquals(EstadoParticipante.PENDIENTE,r.estado());
        assertEquals(PosicionJugador.DEFENSOR,r.posicionPreferida());
        assertFalse(r.reinscripcion());

        var captor = ArgumentCaptor.forClass(
            PartidoParticipante.class
        );

        verify(participantes).saveAndFlush(captor.capture());

        assertSame(jugador,captor.getValue().getUsuario());
        assertSame(partido,captor.getValue().getPartido());
        assertEquals(
            EstadoParticipante.PENDIENTE,
            captor.getValue().getEstado()
        );
    }

    // 02
    @Test
    void pendienteNoConsumeCupos() {

        var r = solicitar();

        assertEquals(1L,r.jugadoresAceptados());
        assertEquals(9L,r.cuposDisponibles());
        assertEquals(EstadoPartido.ABIERTO,r.estadoPartido());
    }

    // 03
    @Test
    void ultimoCupoNoCompletaPartido() {

        partido.setCuposTotales(2);

        var r = solicitar();

        assertEquals(EstadoParticipante.PENDIENTE,r.estado());
        assertEquals(EstadoPartido.ABIERTO,r.estadoPartido());
        assertEquals(1L,r.cuposDisponibles());

        var captor = ArgumentCaptor.forClass(PartidoEvento.class);

        verify(eventos,times(1)).saveAndFlush(captor.capture());

        assertEquals(
            TipoEventoPartido.SOLICITUD_ENVIADA,
            captor.getValue().getTipoEvento()
        );
    }

    // 04
    @Test
    void generaEventoSolicitudEnviada() {

        solicitar();

        var captor = ArgumentCaptor.forClass(PartidoEvento.class);

        verify(eventos,times(1)).saveAndFlush(captor.capture());

        PartidoEvento e = captor.getValue();

        assertSame(partido,e.getPartido());
        assertSame(jugador,e.getActor());
        assertSame(jugador,e.getUsuarioAfectado());

        assertEquals(
            TipoEventoPartido.SOLICITUD_ENVIADA,
            e.getTipoEvento()
        );

        assertEquals(
            "Solicitud de inscripcion por aprobacion",
            e.getDetalle()
        );
    }

    // 05
    @Test
    void actualizaPartidoAunquePermaneceAbierto() {

        var marcaAnterior = partido.getUpdatedAt();

        var r = solicitar();

        verify(partidos,times(1)).saveAndFlush(partido);

        assertTrue(partido.getUpdatedAt().isAfter(marcaAnterior));
        assertEquals(4L,r.version());
        assertEquals(EstadoPartido.ABIERTO,partido.getEstado());
    }

    // 06
    @Test
    void bloqueoAntesDeConsultarParticipantes() {

        solicitar();

        var orden = inOrder(partidos,participantes,eventos);

        orden.verify(partidos).findByIdForUpdate(6L);

        orden.verify(participantes)
            .findByPartido_IdAndUsuario_Id(6L,7L);

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                6L,EstadoParticipante.ACEPTADO
            );

        orden.verify(participantes).saveAndFlush(any());
        orden.verify(partidos).saveAndFlush(partido);
        orden.verify(eventos).saveAndFlush(any());
    }

    // 07
    @Test
    void retiradoReutilizaRegistro() {

        var previo = anterior(EstadoParticipante.RETIRADO);
        var fechaCreacion = previo.getCreatedAt();

        var r = solicitar();

        assertTrue(r.reinscripcion());
        assertEquals(77L,r.participanteId());
        assertEquals(EstadoParticipante.PENDIENTE,r.estado());

        assertEquals(fechaCreacion,previo.getCreatedAt());
        assertEquals(PosicionJugador.DEFENSOR,previo.getPosicionPreferida());
        assertEquals(1L,r.jugadoresAceptados());
        assertEquals(9L,r.cuposDisponibles());

        verify(participantes).saveAndFlush(same(previo));

        var captor = ArgumentCaptor.forClass(PartidoEvento.class);

        verify(eventos,times(1)).saveAndFlush(captor.capture());

        assertEquals(
            TipoEventoPartido.SOLICITUD_ENVIADA,
            captor.getValue().getTipoEvento()
        );

        assertEquals(
            "Nueva solicitud de inscripcion por aprobacion",
            captor.getValue().getDetalle()
        );
    }

    // 08
    @Test
    void pendienteDuplicado() {

        anterior(EstadoParticipante.PENDIENTE);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 09
    @Test
    void aceptadoDuplicado() {

        anterior(EstadoParticipante.ACEPTADO);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 10
    @Test
    void rechazadoNoPuedeReingresar() {

        anterior(EstadoParticipante.RECHAZADO);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 11
    @Test
    void expulsadoNoPuedeReingresar() {

        anterior(EstadoParticipante.EXPULSADO);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 12
    @Test
    void partidoCompleto() {

        partido.setEstado(EstadoPartido.COMPLETO);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 13
    @Test
    void partidoCancelado() {

        partido.setEstado(EstadoPartido.CANCELADO);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 14
    @Test
    void partidoHistorico() {

        partido.setFecha(LocalDate.of(2026,12,6));

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 15
    @Test
    void organizadorNoPuedeSolicitar() {

        partido.setOrganizador(jugador);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 16
    @Test
    void jugadorSuspendido() {

        jugador.setSuspendido(true);

        rechazo(jugador,6L,datos,HttpStatus.FORBIDDEN);
    }

    // 17
    @Test
    void organizadorSuspendido() {

        organizador.setSuspendido(true);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 18
    @Test
    void partidoVinculadoAReserva() {

        partido.setReserva(new Reserva());

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 19
    @Test
    void sinCuposAunqueEstadoAbierto() {

        when(participantes.countByPartido_IdAndEstado(
            6L,EstadoParticipante.ACEPTADO))
            .thenReturn(10L);

        rechazo(jugador,6L,datos,HttpStatus.CONFLICT);
    }

    // 20
    @Test
    void posicionObligatoria() {

        rechazo(
            jugador,
            6L,
            new PartidoInscripcionRequest(null),
            HttpStatus.BAD_REQUEST
        );
    }
}
