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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoParticipanteAceptacion14C2E4C2Test {

    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;

    private PartidoParticipanteDecisionService servicio;

    private User organizador;
    private User sofia;
    private User juan;

    private PartidoAbierto partido;
    private PartidoParticipante solicitud;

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
        sofia = usuario(7L, "Sofia Martinez");
        juan = usuario(6L, "Juan Lopez");

        partido = new PartidoAbierto();

        partido.setId(11L);
        partido.setOrganizador(organizador);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(
            TipoInscripcionPartido.APROBACION
        );

        partido.setCuposTotales(3);
        partido.setVersion(2L);
        partido.setFecha(LocalDate.of(2026, 12, 22));
        partido.setHoraInicio(LocalTime.of(20, 0));
        partido.setHoraFin(LocalTime.of(21, 0));
        partido.setCreatedAt(CREACION);
        partido.setUpdatedAt(CREACION.plusMinutes(10));

        solicitud = new PartidoParticipante();

        solicitud.setId(13L);
        solicitud.setPartido(partido);
        solicitud.setUsuario(sofia);
        solicitud.setEstado(EstadoParticipante.PENDIENTE);
        solicitud.setPosicionPreferida(PosicionJugador.DEFENSOR);
        solicitud.setCreatedAt(CREACION.plusMinutes(7));
        solicitud.setUpdatedAt(CREACION.plusMinutes(7));

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(organizador));

        when(usuarios.findById(7L))
            .thenReturn(Optional.of(sofia));

        when(usuarios.findById(6L))
            .thenReturn(Optional.of(juan));

        when(partidos.findByIdForUpdate(11L))
            .thenReturn(Optional.of(partido));

        when(participantes.findById(13L))
            .thenReturn(Optional.of(solicitud));

        // Simular los contadores antes y despues
        // de modificar la solicitud.

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenAnswer(invocacion ->
            solicitud.getEstado() == EstadoParticipante.ACEPTADO
                ? 2L : 1L
        );

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.PENDIENTE
        )).thenAnswer(invocacion ->
            solicitud.getEstado() == EstadoParticipante.PENDIENTE
                ? 2L : 1L
        );

        when(participantes.saveAndFlush(
            any(PartidoParticipante.class)
        )).thenAnswer(invocacion ->
            invocacion.getArgument(0)
        );

        // Simular exclusivamente en el mock el incremento
        // que Hibernate realiza mediante @Version.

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

    private PartidoParticipanteGestionResponse aceptar() {

        return servicio.aceptar(
            organizador,
            11L,
            13L
        );
    }

    private void sinEscrituras() {

        verify(participantes, never())
            .saveAndFlush(any(PartidoParticipante.class));

        verify(participantes, never())
            .save(any(PartidoParticipante.class));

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

    private void rechazo(
        User actor,
        Long partidoId,
        Long participanteId,
        HttpStatus estado
    ) {

        var estadoAnterior = solicitud.getEstado();

        var estadoPartidoAnterior = partido.getEstado();

        var fechaAnterior = partido.getUpdatedAt();

        ApiException ex = assertThrows(
            ApiException.class,
            () -> servicio.aceptar(
                actor, partidoId, participanteId
            )
        );

        assertEquals(estado, ex.getStatus());

        assertEquals(
            estadoAnterior,
            solicitud.getEstado()
        );

        assertEquals(
            estadoPartidoAnterior,
            partido.getEstado()
        );

        assertEquals(
            fechaAnterior,
            partido.getUpdatedAt()
        );

        sinEscrituras();
    }

    private List<PartidoEvento> eventosGenerados(int cantidad) {

        ArgumentCaptor<PartidoEvento> captor =
            ArgumentCaptor.forClass(PartidoEvento.class);

        verify(eventos, times(cantidad))
            .saveAndFlush(captor.capture());

        verifyNoMoreInteractions(eventos);

        return captor.getAllValues();
    }

    private void verificarEvento(
        PartidoEvento evento,
        TipoEventoPartido tipo,
        User afectado,
        String detalle
    ) {

        assertSame(partido, evento.getPartido());

        assertSame(organizador, evento.getActor());

        assertSame(afectado, evento.getUsuarioAfectado());

        assertEquals(tipo, evento.getTipoEvento());

        assertEquals(detalle, evento.getDetalle());
    }

    // 1
    @Test
    void aceptarSinCompletarPartido() {

        var r = aceptar();

        assertEquals(11L, r.partidoId().longValue());
        assertEquals(13L, r.participanteId().longValue());
        assertEquals(7L, r.usuarioId().longValue());

        assertEquals(EstadoParticipante.ACEPTADO, r.estado());
        assertEquals(PosicionJugador.DEFENSOR, r.posicionPreferida());

        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido());

        assertEquals(3, r.cuposTotales());
        assertEquals(2L, r.jugadoresAceptados());
        assertEquals(1L, r.solicitudesPendientes());
        assertEquals(1L, r.cuposDisponibles());
        assertEquals(3L, r.version().longValue());

        assertEquals(
            EstadoParticipante.ACEPTADO,
            solicitud.getEstado()
        );

        verify(participantes).saveAndFlush(solicitud);
        verify(partidos).saveAndFlush(partido);

        verificarEvento(
            eventosGenerados(1).get(0),
            TipoEventoPartido.PARTICIPANTE_ACEPTADO,
            sofia,
            "Solicitud de inscripcion aceptada"
        );
    }

    // 2
    @Test
    void aceptarUltimoCupoCompletaPartido() {

        partido.setCuposTotales(2);

        var r = aceptar();

        assertEquals(
            EstadoPartido.COMPLETO,
            r.estadoPartido()
        );

        assertEquals(
            EstadoPartido.COMPLETO,
            partido.getEstado()
        );

        assertEquals(2L, r.jugadoresAceptados());
        assertEquals(1L, r.solicitudesPendientes());
        assertEquals(0L, r.cuposDisponibles());
        assertEquals(3L, r.version().longValue());

        var generados = eventosGenerados(2);

        verificarEvento(
            generados.get(0),
            TipoEventoPartido.PARTICIPANTE_ACEPTADO,
            sofia,
            "Solicitud de inscripcion aceptada"
        );

        verificarEvento(
            generados.get(1),
            TipoEventoPartido.PARTIDO_COMPLETO,
            null,
            "Se ocuparon todos los cupos"
        );
    }

    // 3
    @Test
    void conservaIdentidadPosicionYCreacion() {

        var fechaOriginal = solicitud.getCreatedAt();

        var r = aceptar();

        assertEquals(13L, solicitud.getId().longValue());

        assertSame(sofia, solicitud.getUsuario());

        assertSame(partido, solicitud.getPartido());

        assertEquals(
            PosicionJugador.DEFENSOR,
            solicitud.getPosicionPreferida()
        );

        assertEquals(
            fechaOriginal,
            solicitud.getCreatedAt()
        );

        assertEquals(7L, r.usuarioId().longValue());

        assertEquals(
            CREACION,
            partido.getCreatedAt()
        );

        verify(participantes).saveAndFlush(solicitud);
    }

    // 4
    @Test
    void segundaAceptacionNoDuplicaEventos() {

        aceptar();

        ApiException ex = assertThrows(
            ApiException.class,
            this::aceptar
        );

        assertEquals(
            HttpStatus.CONFLICT,
            ex.getStatus()
        );

        assertEquals(
            EstadoParticipante.ACEPTADO,
            solicitud.getEstado()
        );

        assertEquals(
            3L,
            partido.getVersion().longValue()
        );

        verify(participantes, times(1))
            .saveAndFlush(solicitud);

        verify(partidos, times(1))
            .saveAndFlush(partido);

        eventosGenerados(1);
    }

    // 5
    @Test
    void sinAutenticacion() {

        rechazo(
            null, 11L, 13L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(
            usuarios, partidos, participantes
        );
    }

    // 6
    @Test
    void autenticacionConIdInvalido() {

        rechazo(
            new User(), 11L, 13L,
            HttpStatus.UNAUTHORIZED
        );

        rechazo(
            usuario(0L, "Invalido"), 11L, 13L,
            HttpStatus.UNAUTHORIZED
        );

        rechazo(
            usuario(-1L, "Invalido"), 11L, 13L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(
            usuarios, partidos, participantes
        );
    }

    // 7
    @Test
    void usuarioAutenticadoYaNoExiste() {

        when(usuarios.findById(1L))
            .thenReturn(Optional.empty());

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 8
    @Test
    void organizadorSuspendidoEnBase() {

        User suspendido = mock(User.class);

        when(suspendido.isEnabled())
            .thenReturn(false);

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(suspendido));

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.FORBIDDEN
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 9
    @Test
    void identificadorPartidoInvalido() {

        rechazo(
            organizador, null, 13L,
            HttpStatus.BAD_REQUEST
        );

        rechazo(
            organizador, 0L, 13L,
            HttpStatus.BAD_REQUEST
        );

        rechazo(
            organizador, -1L, 13L,
            HttpStatus.BAD_REQUEST
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 10
    @Test
    void identificadorParticipanteInvalido() {

        rechazo(
            organizador, 11L, null,
            HttpStatus.BAD_REQUEST
        );

        rechazo(
            organizador, 11L, 0L,
            HttpStatus.BAD_REQUEST
        );

        rechazo(
            organizador, 11L, -1L,
            HttpStatus.BAD_REQUEST
        );

        verifyNoInteractions(partidos, participantes);
    }

    // 11
    @Test
    void partidoInexistente() {

        when(partidos.findByIdForUpdate(999L))
            .thenReturn(Optional.empty());

        rechazo(
            organizador, 999L, 13L,
            HttpStatus.NOT_FOUND
        );

        verifyNoInteractions(participantes);
    }

    // 12
    @Test
    void jugadorAjenoNoPuedeAceptar() {

        rechazo(
            sofia, 11L, 13L,
            HttpStatus.FORBIDDEN
        );

        rechazo(
            juan, 11L, 13L,
            HttpStatus.FORBIDDEN
        );

        verifyNoInteractions(participantes);
    }

    // 13
    @Test
    void participanteInexistente() {

        when(participantes.findById(999L))
            .thenReturn(Optional.empty());

        rechazo(
            organizador, 11L, 999L,
            HttpStatus.NOT_FOUND
        );
    }

    // 14
    @Test
    void participantePerteneceAOtroPartido() {

        PartidoAbierto otro = new PartidoAbierto();

        otro.setId(10L);

        solicitud.setPartido(otro);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.NOT_FOUND
        );

        assertSame(otro, solicitud.getPartido());

        verify(participantes, never())
            .countByPartido_IdAndEstado(
                anyLong(), any(EstadoParticipante.class)
            );
    }

    // 15
    @Test
    void noPuedeAceptarSuPropiaParticipacion() {

        solicitud.setUsuario(organizador);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );
    }

    // 16
    @Test
    void estadosDistintosDePendienteBloqueados() {

        for (EstadoParticipante estado :
            EstadoParticipante.values()) {

            if (estado == EstadoParticipante.PENDIENTE) {
                continue;
            }

            solicitud.setEstado(estado);

            rechazo(
                organizador, 11L, 13L,
                HttpStatus.CONFLICT
            );
        }
    }

    // 17
    @Test
    void jugadorSuspendidoNoPuedeSerAceptado() {

        User suspendido = mock(User.class);

        when(suspendido.getId())
            .thenReturn(7L);

        when(suspendido.isEnabled())
            .thenReturn(false);

        solicitud.setUsuario(suspendido);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        verify(participantes, never())
            .countByPartido_IdAndEstado(
                anyLong(), any(EstadoParticipante.class)
            );
    }

    // 18
    @Test
    void organizadorNoDisponibleEnPartido() {

        User suspendido = mock(User.class);

        when(suspendido.getId())
            .thenReturn(1L);

        when(suspendido.isEnabled())
            .thenReturn(false);

        partido.setOrganizador(suspendido);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 19
    @Test
    void partidoVinculadoAReservaBloqueado() {

        partido.setReserva(new Reserva());

        rechazo(
            organizador, 11L, 13L,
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

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        partido.setTipoInscripcion(null);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 21
    @Test
    void estadosPartidoDistintosDeAbiertoBloqueados() {

        for (EstadoPartido estado :
            EstadoPartido.values()) {

            if (estado == EstadoPartido.ABIERTO) {
                continue;
            }

            partido.setEstado(estado);

            rechazo(
                organizador, 11L, 13L,
                HttpStatus.CONFLICT
            );
        }

        verifyNoInteractions(participantes);
    }

    // 22
    @Test
    void partidoHistoricoOEnHorarioExactoBloqueado() {

        partido.setFecha(LocalDate.of(2020, 1, 1));

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        LocalDateTime ahora = LocalDateTime.now(RELOJ);

        partido.setFecha(ahora.toLocalDate());
        partido.setHoraInicio(ahora.toLocalTime());

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // 23
    @Test
    void capacidadAlcanzadaOSuperadaBloqueada() {

        partido.setCuposTotales(2);

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenReturn(2L, 3L);

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );
    }

    // 24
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

        rechazo(
            organizador, 11L, 13L,
            HttpStatus.CONFLICT
        );

        verify(participantes).findById(13L);

        verify(participantes)
            .countByPartido_IdAndEstado(
                11L, EstadoParticipante.ACEPTADO
            );

        verify(relojVariable, times(2)).instant();
    }

    // 25
    @Test
    void marcaTemporalIgualFuerzaActualizacion() {

        LocalDateTime marca =
            LocalDateTime.ofInstant(
                AHORA, ZoneOffset.UTC
            );

        partido.setUpdatedAt(marca);

        var r = aceptar();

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

    // 26
    @Test
    void bloqueoAntesDeConsultarYCambiarParticipantes() {

        partido.setCuposTotales(2);

        aceptar();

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
            .findById(13L);

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                11L, EstadoParticipante.ACEPTADO
            );

        orden.verify(participantes)
            .saveAndFlush(solicitud);

        orden.verify(partidos)
            .saveAndFlush(partido);

        orden.verify(eventos, times(2))
            .saveAndFlush(any(PartidoEvento.class));

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                11L, EstadoParticipante.ACEPTADO
            );

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                11L, EstadoParticipante.PENDIENTE
            );

        orden.verifyNoMoreInteractions();
    }

    // 27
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
                this::aceptar
            )
        );

        verify(partidos, never())
            .saveAndFlush(any(PartidoAbierto.class));

        verifyNoInteractions(eventos);
    }

    // 28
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
                this::aceptar
            )
        );

        verify(participantes)
            .saveAndFlush(solicitud);

        verifyNoInteractions(eventos);
    }

    // 29
    @Test
    void falloPrimerEventoSePropaga() {

        partido.setCuposTotales(2);

        var fallo =
            new IllegalStateException("Fallo auditoria");

        doThrow(fallo)
            .when(eventos)
            .saveAndFlush(any(PartidoEvento.class));

        assertSame(
            fallo,
            assertThrows(
                IllegalStateException.class,
                this::aceptar
            )
        );

        verify(participantes)
            .saveAndFlush(solicitud);

        verify(partidos)
            .saveAndFlush(partido);

        verify(eventos, times(1))
            .saveAndFlush(any(PartidoEvento.class));
    }

    // 30
    @Test
    void falloSegundoEventoSePropaga() {

        partido.setCuposTotales(2);

        var fallo =
            new IllegalStateException("Fallo partido completo");

        when(eventos.saveAndFlush(
            any(PartidoEvento.class)
        )).thenAnswer(invocacion -> {

            PartidoEvento evento = invocacion.getArgument(0);

            if (evento.getTipoEvento() ==
                TipoEventoPartido.PARTIDO_COMPLETO) {

                throw fallo;
            }

            return evento;
        });

        assertSame(
            fallo,
            assertThrows(
                IllegalStateException.class,
                this::aceptar
            )
        );

        var generados = eventosGenerados(2);

        assertEquals(
            TipoEventoPartido.PARTICIPANTE_ACEPTADO,
            generados.get(0).getTipoEvento()
        );

        assertEquals(
            TipoEventoPartido.PARTIDO_COMPLETO,
            generados.get(1).getTipoEvento()
        );
    }

    // 31
    @Test
    void transaccionDeEscrituraReadCommitted() throws Exception {

        var metodo =
            PartidoParticipanteDecisionService.class.getMethod(
                "aceptar",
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

    // 32
    @Test
    void controladorDelegaIdentidadYParticipante() {

        var respuesta = aceptar();

        var servicioMock =
            mock(PartidoParticipanteDecisionService.class);

        var controlador =
            new PartidoParticipanteDecisionController(
                servicioMock
            );

        when(servicioMock.aceptar(
            organizador, 11L, 13L
        )).thenReturn(respuesta);

        assertSame(
            respuesta,
            controlador.aceptar(
                organizador, 11L, 13L
            )
        );

        verify(servicioMock)
            .aceptar(organizador, 11L, 13L);

        verifyNoMoreInteractions(servicioMock);
    }
}
