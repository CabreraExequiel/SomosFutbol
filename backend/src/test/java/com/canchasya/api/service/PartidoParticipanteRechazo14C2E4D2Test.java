package com.canchasya.api.service;

import com.canchasya.api.controller.PartidoParticipanteDecisionController;
import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoParticipanteRechazo14C2E4D2Test {

    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;

    private PartidoParticipanteDecisionService servicio;

    private User organizador;
    private User juan;
    private User sofia;

    private PartidoAbierto partido;
    private PartidoParticipante solicitud;

    private long cantidadAceptados;

    private static final ZoneId ZONA =
        ZoneId.of("America/Argentina/Buenos_Aires");

    private static final Instant AHORA =
        Instant.parse("2026-12-08T12:00:00Z");

    private static final Clock RELOJ =
        Clock.fixed(AHORA, ZONA);

    private static final LocalDateTime CREACION =
        LocalDateTime.of(2026, 12, 8, 3, 49, 33);

    @BeforeEach
    void preparar() {

        partidos = mock(PartidoAbiertoRepository.class);
        participantes = mock(PartidoParticipanteRepository.class);
        eventos = mock(PartidoEventoRepository.class);
        usuarios = mock(UserRepository.class);

        servicio = new PartidoParticipanteDecisionService(
            partidos,
            participantes,
            eventos,
            usuarios,
            RELOJ
        );

        organizador = usuario(1L, "Organizador");
        juan = usuario(6L, "Juan Lopez");
        sofia = usuario(7L, "Sofia Martinez");

        partido = new PartidoAbierto();

        partido.setId(11L);
        partido.setOrganizador(organizador);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(
            TipoInscripcionPartido.APROBACION
        );

        partido.setCuposTotales(2);
        partido.setVersion(2L);
        partido.setFecha(LocalDate.of(2026, 12, 22));
        partido.setHoraInicio(LocalTime.of(20, 0));
        partido.setHoraFin(LocalTime.of(21, 0));
        partido.setCreatedAt(CREACION);
        partido.setUpdatedAt(CREACION.plusMinutes(10));

        solicitud = new PartidoParticipante();

        solicitud.setId(14L);
        solicitud.setPartido(partido);
        solicitud.setUsuario(juan);
        solicitud.setEstado(EstadoParticipante.PENDIENTE);
        solicitud.setPosicionPreferida(
            PosicionJugador.MEDIOCAMPISTA
        );

        solicitud.setCreatedAt(CREACION.plusMinutes(10));
        solicitud.setUpdatedAt(CREACION.plusMinutes(10));

        cantidadAceptados = 1L;

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(organizador));

        when(usuarios.findById(6L))
            .thenReturn(Optional.of(juan));

        when(usuarios.findById(7L))
            .thenReturn(Optional.of(sofia));

        when(partidos.findByIdForUpdate(11L))
            .thenReturn(Optional.of(partido));

        when(participantes.findById(14L))
            .thenReturn(Optional.of(solicitud));

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenAnswer(invocacion -> cantidadAceptados);

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.PENDIENTE
        )).thenAnswer(invocacion ->

            (partido.getEstado() == EstadoPartido.COMPLETO
                ? 0L : 1L)
            +
            (solicitud.getEstado() == EstadoParticipante.PENDIENTE
                ? 1L : 0L)
        );

        when(participantes.saveAndFlush(
            any(PartidoParticipante.class)
        )).thenAnswer(invocacion ->
            invocacion.getArgument(0)
        );

        // Simulacion del incremento de version de Hibernate.

        when(partidos.saveAndFlush(
            any(PartidoAbierto.class)
        )).thenAnswer(invocacion -> {

            PartidoAbierto p = invocacion.getArgument(0);

            p.setVersion(p.getVersion() + 1L);

            return p;
        });
    }

    private User usuario(Long id, String nombre) {

        User u = new User();

        u.setId(id);
        u.setName(nombre);

        return u;
    }

    private PartidoParticipanteGestionResponse rechazar() {

        return servicio.rechazar(
            organizador,
            11L,
            14L
        );
    }

    private void sinEscrituras() {

        verify(participantes, never())
            .saveAndFlush(any(PartidoParticipante.class));

        verify(participantes, never())
            .save(any(PartidoParticipante.class));

        verify(participantes, never())
            .deleteById(anyLong());

        verify(participantes, never())
            .delete(any(PartidoParticipante.class));

        verify(partidos, never())
            .saveAndFlush(any(PartidoAbierto.class));

        verify(partidos, never())
            .save(any(PartidoAbierto.class));

        verifyNoInteractions(eventos);

        assertEquals(
            2L,
            partido.getVersion().longValue()
        );
    }

    private void bloqueado(
        User actor,
        Long partidoId,
        Long participanteId,
        HttpStatus esperado
    ) {

        var estadoAnterior = solicitud.getEstado();

        var estadoPartidoAnterior = partido.getEstado();

        var actualizadoPartido = partido.getUpdatedAt();

        var actualizadoParticipante = solicitud.getUpdatedAt();

        ApiException ex = assertThrows(
            ApiException.class,
            () -> servicio.rechazar(
                actor,
                partidoId,
                participanteId
            )
        );

        assertEquals(esperado, ex.getStatus());

        assertEquals(
            estadoAnterior,
            solicitud.getEstado()
        );

        assertEquals(
            estadoPartidoAnterior,
            partido.getEstado()
        );

        assertEquals(
            actualizadoPartido,
            partido.getUpdatedAt()
        );

        assertEquals(
            actualizadoParticipante,
            solicitud.getUpdatedAt()
        );

        sinEscrituras();
    }

    private void verificarEventoRechazo(User afectado) {

        ArgumentCaptor<PartidoEvento> captor =
            ArgumentCaptor.forClass(PartidoEvento.class);

        verify(eventos, times(1))
            .saveAndFlush(captor.capture());

        PartidoEvento evento = captor.getValue();

        assertSame(partido, evento.getPartido());

        assertSame(organizador, evento.getActor());

        assertSame(afectado, evento.getUsuarioAfectado());

        assertEquals(
            TipoEventoPartido.PARTICIPANTE_RECHAZADO,
            evento.getTipoEvento()
        );

        assertEquals(
            "Solicitud de inscripcion rechazada",
            evento.getDetalle()
        );

        verifyNoMoreInteractions(eventos);
    }

    // 1
    @Test
    void rechazarEnPartidoAbiertoConservaCupos() {

        var creacionOriginal = solicitud.getCreatedAt();

        var r = rechazar();

        assertEquals(11L, r.partidoId().longValue());
        assertEquals(14L, r.participanteId().longValue());
        assertEquals(6L, r.usuarioId().longValue());

        assertEquals(
            EstadoParticipante.RECHAZADO,
            r.estado()
        );

        assertEquals(
            PosicionJugador.MEDIOCAMPISTA,
            r.posicionPreferida()
        );

        assertEquals(
            EstadoPartido.ABIERTO,
            r.estadoPartido()
        );

        assertEquals(2, r.cuposTotales());
        assertEquals(1L, r.jugadoresAceptados());
        assertEquals(1L, r.solicitudesPendientes());
        assertEquals(1L, r.cuposDisponibles());
        assertEquals(3L, r.version().longValue());

        assertEquals(
            EstadoParticipante.RECHAZADO,
            solicitud.getEstado()
        );

        assertSame(juan, solicitud.getUsuario());
        assertSame(partido, solicitud.getPartido());

        assertEquals(
            creacionOriginal,
            solicitud.getCreatedAt()
        );

        assertEquals(
            CREACION,
            partido.getCreatedAt()
        );

        verify(participantes).saveAndFlush(solicitud);

        verify(partidos).saveAndFlush(partido);

        verify(participantes, never())
            .deleteById(anyLong());

        verify(participantes, never())
            .delete(any(PartidoParticipante.class));

        verificarEventoRechazo(juan);
    }

    // 2
    @Test
    void rechazarEnPartidoCompletoNoReabrePartido() {

        partido.setEstado(EstadoPartido.COMPLETO);

        cantidadAceptados = 2L;

        var r = rechazar();

        assertEquals(
            EstadoParticipante.RECHAZADO,
            r.estado()
        );

        assertEquals(
            EstadoPartido.COMPLETO,
            r.estadoPartido()
        );

        assertEquals(
            EstadoPartido.COMPLETO,
            partido.getEstado()
        );

        assertEquals(2L, r.jugadoresAceptados());
        assertEquals(0L, r.solicitudesPendientes());
        assertEquals(0L, r.cuposDisponibles());
        assertEquals(3L, r.version().longValue());

        verificarEventoRechazo(juan);
    }

    // 3
    @Test
    void permiteRechazarJugadorSuspendido() {

        User suspendido = mock(User.class);

        when(suspendido.getId()).thenReturn(6L);

        when(suspendido.isEnabled()).thenReturn(false);

        solicitud.setUsuario(suspendido);

        var r = rechazar();

        assertEquals(
            EstadoParticipante.RECHAZADO,
            r.estado()
        );

        assertEquals(6L, r.usuarioId().longValue());

        assertEquals(1L, r.cuposDisponibles());

        verificarEventoRechazo(suspendido);
    }

    // 4
    @Test
    void rechazoDuplicadoNoGeneraOtroEvento() {

        rechazar();

        var fecha = partido.getUpdatedAt();

        ApiException ex = assertThrows(
            ApiException.class,
            this::rechazar
        );

        assertEquals(
            HttpStatus.CONFLICT,
            ex.getStatus()
        );

        assertEquals(
            EstadoParticipante.RECHAZADO,
            solicitud.getEstado()
        );

        assertEquals(
            3L,
            partido.getVersion().longValue()
        );

        assertEquals(fecha, partido.getUpdatedAt());

        verify(participantes, times(1))
            .saveAndFlush(solicitud);

        verify(partidos, times(1))
            .saveAndFlush(partido);

        verificarEventoRechazo(juan);
    }

    // 5
    @Test
    void noPermiteAceptarUnaSolicitudRechazada() {

        rechazar();

        ApiException ex = assertThrows(
            ApiException.class,
            () -> servicio.aceptar(
                organizador,
                11L,
                14L
            )
        );

        assertEquals(
            HttpStatus.CONFLICT,
            ex.getStatus()
        );

        assertEquals(
            EstadoParticipante.RECHAZADO,
            solicitud.getEstado()
        );

        assertEquals(
            EstadoPartido.ABIERTO,
            partido.getEstado()
        );

        assertEquals(
            3L,
            partido.getVersion().longValue()
        );

        verify(participantes, times(1))
            .saveAndFlush(solicitud);

        verify(partidos, times(1))
            .saveAndFlush(partido);

        verificarEventoRechazo(juan);
    }

    // 6
    @Test
    void sinAutenticacion() {

        bloqueado(
            null, 11L, 14L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(
            usuarios, partidos, participantes
        );
    }

    // 7
    @Test
    void autenticacionConIdInvalido() {

        bloqueado(
            new User(), 11L, 14L,
            HttpStatus.UNAUTHORIZED
        );

        bloqueado(
            usuario(0L, "Invalido"),
            11L, 14L,
            HttpStatus.UNAUTHORIZED
        );

        bloqueado(
            usuario(-1L, "Invalido"),
            11L, 14L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(
            usuarios, partidos, participantes
        );
    }

    // 8
    @Test
    void usuarioAutenticadoInexistente() {

        when(usuarios.findById(1L))
            .thenReturn(Optional.empty());

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 9
    @Test
    void organizadorSuspendidoNoPuedeRechazar() {

        User suspendido = mock(User.class);

        when(suspendido.isEnabled())
            .thenReturn(false);

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(suspendido));

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.FORBIDDEN
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 10
    @Test
    void identificadorPartidoInvalido() {

        for (Long id : new Long[]{null, 0L, -1L}) {

            bloqueado(
                organizador, id, 14L,
                HttpStatus.BAD_REQUEST
            );
        }

        verifyNoInteractions(partidos, participantes);
    }

    // 11
    @Test
    void identificadorParticipanteInvalido() {

        for (Long id : new Long[]{null, 0L, -1L}) {

            bloqueado(
                organizador, 11L, id,
                HttpStatus.BAD_REQUEST
            );
        }

        verifyNoInteractions(partidos, participantes);
    }

    // 12
    @Test
    void partidoInexistente() {

        when(partidos.findByIdForUpdate(999L))
            .thenReturn(Optional.empty());

        bloqueado(
            organizador, 999L, 14L,
            HttpStatus.NOT_FOUND
        );

        verifyNoInteractions(participantes);
    }

    // 13
    @Test
    void usuarioAjenoNoPuedeRechazar() {

        bloqueado(
            sofia, 11L, 14L,
            HttpStatus.FORBIDDEN
        );

        bloqueado(
            juan, 11L, 14L,
            HttpStatus.FORBIDDEN
        );

        verifyNoInteractions(participantes);
    }

    // 14
    @Test
    void participanteInexistente() {

        when(participantes.findById(999L))
            .thenReturn(Optional.empty());

        bloqueado(
            organizador, 11L, 999L,
            HttpStatus.NOT_FOUND
        );
    }

    // 15
    @Test
    void participanteDeOtroPartidoNoDisponible() {

        PartidoAbierto otro = new PartidoAbierto();

        otro.setId(10L);

        solicitud.setPartido(otro);

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.NOT_FOUND
        );

        assertSame(otro, solicitud.getPartido());

        verify(participantes, never())
            .countByPartido_IdAndEstado(
                anyLong(),
                any(EstadoParticipante.class)
            );
    }

    // 16
    @Test
    void noPermiteRechazarAlPropioOrganizador() {

        solicitud.setUsuario(organizador);

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );
    }

    // 17
    @Test
    void estadosDistintosDePendienteBloqueados() {

        for (EstadoParticipante estado :
            EstadoParticipante.values()) {

            if (estado == EstadoParticipante.PENDIENTE) {
                continue;
            }

            solicitud.setEstado(estado);

            bloqueado(
                organizador, 11L, 14L,
                HttpStatus.CONFLICT
            );
        }
    }

    // 18
    @Test
    void organizadorNoDisponibleEnPartido() {

        User suspendido = mock(User.class);

        when(suspendido.getId()).thenReturn(1L);

        when(suspendido.isEnabled()).thenReturn(false);

        partido.setOrganizador(suspendido);

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 19
    @Test
    void partidoVinculadoAReservaBloqueado() {

        partido.setReserva(new Reserva());

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 20
    @Test
    void partidoSinModalidadAprobacionBloqueado() {

        partido.setTipoInscripcion(
            TipoInscripcionPartido.DIRECTA
        );

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );

        partido.setTipoInscripcion(null);

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 21
    @Test
    void estadosDistintosDeAbiertoYCompletoBloqueados() {

        for (EstadoPartido estado :
            EstadoPartido.values()) {

            if (estado == EstadoPartido.ABIERTO ||
                estado == EstadoPartido.COMPLETO) {

                continue;
            }

            partido.setEstado(estado);

            bloqueado(
                organizador, 11L, 14L,
                HttpStatus.CONFLICT
            );
        }

        verifyNoInteractions(participantes);
    }

    // 22
    @Test
    void partidoHistoricoOEnHorarioExactoBloqueado() {

        for (EstadoPartido estado :
            new EstadoPartido[]{
                EstadoPartido.ABIERTO,
                EstadoPartido.COMPLETO
            }) {

            partido.setEstado(estado);

            partido.setFecha(LocalDate.of(2020, 1, 1));

            bloqueado(
                organizador, 11L, 14L,
                HttpStatus.CONFLICT
            );

            LocalDateTime ahora =
                LocalDateTime.now(RELOJ);

            partido.setFecha(ahora.toLocalDate());

            partido.setHoraInicio(ahora.toLocalTime());

            bloqueado(
                organizador, 11L, 14L,
                HttpStatus.CONFLICT
            );
        }

        verifyNoInteractions(participantes);
    }

    // 23
    @Test
    void revalidaHorarioAntesDeEscribir() {

        Clock relojVariable = mock(Clock.class);

        when(relojVariable.getZone())
            .thenReturn(ZONA);

        Instant inicio = LocalDateTime.of(
            partido.getFecha(),
            partido.getHoraInicio()
        ).atZone(ZONA).toInstant();

        when(relojVariable.instant())
            .thenReturn(
                inicio.minusSeconds(1),
                inicio
            );

        servicio = new PartidoParticipanteDecisionService(
            partidos,
            participantes,
            eventos,
            usuarios,
            relojVariable
        );

        bloqueado(
            organizador, 11L, 14L,
            HttpStatus.CONFLICT
        );

        verify(participantes).findById(14L);

        verify(relojVariable, times(2)).instant();

        verify(participantes, never())
            .countByPartido_IdAndEstado(
                anyLong(),
                any(EstadoParticipante.class)
            );
    }

    // 24
    @Test
    void marcaTemporalIgualFuerzaActualizacion() {

        LocalDateTime marca =
            LocalDateTime.ofInstant(
                AHORA,
                ZoneOffset.UTC
            );

        partido.setUpdatedAt(marca);

        var r = rechazar();

        assertEquals(
            marca.plusNanos(1000),
            partido.getUpdatedAt()
        );

        assertEquals(
            3L,
            r.version().longValue()
        );

        verify(partidos).saveAndFlush(partido);
    }

    // 25
    @Test
    void bloqueoYEscriturasEnOrdenCorrecto() {

        rechazar();

        var orden = inOrder(
            usuarios,
            partidos,
            participantes,
            eventos
        );

        orden.verify(usuarios).findById(1L);

        orden.verify(partidos)
            .findByIdForUpdate(11L);

        orden.verify(participantes)
            .findById(14L);

        orden.verify(participantes)
            .saveAndFlush(solicitud);

        orden.verify(partidos)
            .saveAndFlush(partido);

        orden.verify(eventos)
            .saveAndFlush(any(PartidoEvento.class));

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                11L,
                EstadoParticipante.ACEPTADO
            );

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                11L,
                EstadoParticipante.PENDIENTE
            );

        orden.verifyNoMoreInteractions();

        verify(participantes, times(1))
            .countByPartido_IdAndEstado(
                11L,
                EstadoParticipante.ACEPTADO
            );
    }

    // 26
    @Test
    void falloAlGuardarParticipanteSePropaga() {

        var fallo =
            new IllegalStateException("Fallo participante");

        doThrow(fallo)
            .when(participantes)
            .saveAndFlush(solicitud);

        assertSame(
            fallo,
            assertThrows(
                IllegalStateException.class,
                this::rechazar
            )
        );

        verify(partidos, never())
            .saveAndFlush(any(PartidoAbierto.class));

        verifyNoInteractions(eventos);
    }

    // 27
    @Test
    void falloAlGuardarPartidoSePropaga() {

        var fallo =
            new IllegalStateException("Fallo partido");

        doThrow(fallo)
            .when(partidos)
            .saveAndFlush(partido);

        assertSame(
            fallo,
            assertThrows(
                IllegalStateException.class,
                this::rechazar
            )
        );

        verify(participantes)
            .saveAndFlush(solicitud);

        verifyNoInteractions(eventos);
    }

    // 28
    @Test
    void falloAlRegistrarEventoSePropaga() {

        var fallo =
            new IllegalStateException("Fallo auditoria");

        doThrow(fallo)
            .when(eventos)
            .saveAndFlush(any(PartidoEvento.class));

        assertSame(
            fallo,
            assertThrows(
                IllegalStateException.class,
                this::rechazar
            )
        );

        verify(participantes)
            .saveAndFlush(solicitud);

        verify(partidos)
            .saveAndFlush(partido);

        verificarEventoRechazo(juan);

        verify(participantes, never())
            .countByPartido_IdAndEstado(
                anyLong(),
                any(EstadoParticipante.class)
            );
    }

    // 29
    @Test
    void transaccionDeEscrituraReadCommitted() throws Exception {

        var metodo =
            PartidoParticipanteDecisionService.class.getMethod(
                "rechazar",
                User.class,
                Long.class,
                Long.class
            );

        Transactional tx =
            metodo.getAnnotation(Transactional.class);

        assertNotNull(tx);

        assertFalse(tx.readOnly());

        assertEquals(
            Isolation.READ_COMMITTED,
            tx.isolation()
        );

        assertEquals(0, tx.noRollbackFor().length);
        assertEquals(0, tx.noRollbackForClassName().length);
    }

    // 30
    @Test
    void controladorDelegaIdentidadYParticipante() {

        var respuesta = rechazar();

        var servicioMock =
            mock(PartidoParticipanteDecisionService.class);

        var controlador =
            new PartidoParticipanteDecisionController(
                servicioMock
            );

        when(servicioMock.rechazar(
            organizador,
            11L,
            14L
        )).thenReturn(respuesta);

        assertSame(
            respuesta,
            controlador.rechazar(
                organizador,
                11L,
                14L
            )
        );

        verify(servicioMock)
            .rechazar(organizador, 11L, 14L);

        verifyNoMoreInteractions(servicioMock);
    }
}
