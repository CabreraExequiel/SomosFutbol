package com.canchasya.api.service;

import com.canchasya.api.controller.PartidoParticipanteGestionController;
import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoParticipanteConsulta14C2E4B2Test {

    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private UserRepository usuarios;

    private PartidoParticipanteGestionService servicio;

    private User organizador;
    private User sofia;
    private User juan;

    private PartidoAbierto partido;

    private PartidoParticipante pOrganizador;
    private PartidoParticipante pSofia;
    private PartidoParticipante pJuan;

    private static final LocalDateTime CREACION =
        LocalDateTime.of(2026, 12, 8, 3, 49, 33);

    @BeforeEach
    void preparar() {

        partidos = mock(PartidoAbiertoRepository.class);
        participantes = mock(PartidoParticipanteRepository.class);
        usuarios = mock(UserRepository.class);

        servicio = new PartidoParticipanteGestionService(
            partidos,
            participantes,
            usuarios
        );

        organizador = usuario(1L, "Organizador");
        sofia = usuario(7L, "Sofia Martinez");
        juan = usuario(6L, "Juan Lopez");

        partido = new PartidoAbierto();
        partido.setId(11L);
        partido.setOrganizador(organizador);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setVersion(2L);
        partido.setCuposTotales(2);
        partido.setFecha(LocalDate.of(2026, 12, 22));

        pOrganizador = participante(
            12L, organizador, EstadoParticipante.ACEPTADO,
            PosicionJugador.CUALQUIERA, CREACION
        );

        pSofia = participante(
            13L, sofia, EstadoParticipante.PENDIENTE,
            PosicionJugador.DEFENSOR, CREACION.plusMinutes(7)
        );

        pJuan = participante(
            14L, juan, EstadoParticipante.PENDIENTE,
            PosicionJugador.MEDIOCAMPISTA, CREACION.plusMinutes(10)
        );

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(organizador));

        when(usuarios.findById(7L))
            .thenReturn(Optional.of(sofia));

        when(usuarios.findById(6L))
            .thenReturn(Optional.of(juan));

        when(partidos.findById(11L))
            .thenReturn(Optional.of(partido));

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenReturn(1L);

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.PENDIENTE
        )).thenReturn(2L);

        paginaTodos(
            0, 20,
            List.of(pOrganizador, pSofia, pJuan),
            3L
        );
    }

    private User usuario(Long id, String nombre) {

        User usuario = new User();
        usuario.setId(id);
        usuario.setName(nombre);
        return usuario;
    }

    private PartidoParticipante participante(
        Long id,
        User usuario,
        EstadoParticipante estado,
        PosicionJugador posicion,
        LocalDateTime fecha
    ) {

        PartidoParticipante p = new PartidoParticipante();

        p.setId(id);
        p.setPartido(partido);
        p.setUsuario(usuario);
        p.setEstado(estado);
        p.setPosicionPreferida(posicion);
        p.setCreatedAt(fecha);
        p.setUpdatedAt(fecha);

        return p;
    }

    private void paginaTodos(
        int pagina,
        int tamanio,
        List<PartidoParticipante> contenido,
        long total
    ) {

        var pageable = PageRequest.of(pagina, tamanio);

        when(participantes.findByPartido_IdOrderByCreatedAtAscIdAsc(
            11L, pageable
        )).thenReturn(new PageImpl<>(contenido, pageable, total));
    }

    private void paginaFiltrada(
        EstadoParticipante estado,
        List<PartidoParticipante> contenido,
        long total
    ) {

        var pageable = PageRequest.of(0, 20);

        when(participantes.findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
            11L, estado, pageable
        )).thenReturn(new PageImpl<>(contenido, pageable, total));
    }

    private PartidoParticipantePaginaResponse listar() {

        return servicio.listar(organizador, 11L, null, 0, 20);
    }

    private void contadores(PartidoParticipantePaginaResponse r) {

        assertEquals(1L, r.jugadoresAceptados());
        assertEquals(2L, r.solicitudesPendientes());
        assertEquals(1L, r.cuposDisponibles());
    }

    private void rechazo(
        User usuario,
        Long partidoId,
        int pagina,
        int tamanio,
        HttpStatus esperado
    ) {

        ApiException ex = assertThrows(
            ApiException.class,
            () -> servicio.listar(
                usuario, partidoId, null, pagina, tamanio
            )
        );

        assertEquals(esperado, ex.getStatus());

        verifyNoInteractions(participantes);
    }

    @AfterEach
    void noEscriturasNiBloqueos() {

        verify(partidos, never()).findByIdForUpdate(anyLong());

        verify(partidos, never()).save(any(PartidoAbierto.class));
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verify(partidos, never()).deleteById(anyLong());
        verify(partidos, never()).deleteAll();

        verify(participantes, never()).save(any(PartidoParticipante.class));
        verify(participantes, never()).saveAndFlush(any(PartidoParticipante.class));
        verify(participantes, never()).deleteById(anyLong());
        verify(participantes, never()).deleteAll();
    }

    // 1
    @Test
    void listarTodosConIdentidadesYContadores() {

        var r = listar();

        assertEquals(11L, r.partidoId().longValue());
        assertEquals(2L, r.version().longValue());
        assertEquals(EstadoPartido.ABIERTO, r.estadoPartido());
        assertEquals(TipoInscripcionPartido.APROBACION, r.tipoInscripcion());
        assertEquals(2, r.cuposTotales());

        contadores(r);

        assertEquals(3, r.contenido().size());
        assertEquals(3L, r.totalElementos());
        assertEquals(1, r.totalPaginas());
        assertEquals(0, r.pagina());
        assertEquals(20, r.tamanio());
        assertTrue(r.primera());
        assertTrue(r.ultima());

        var primero = r.contenido().get(0);

        assertEquals(12L, primero.participanteId().longValue());
        assertEquals(1L, primero.usuarioId().longValue());
        assertEquals("Organizador", primero.nombre());
        assertTrue(primero.organizador());

        var segundo = r.contenido().get(1);

        assertEquals(13L, segundo.participanteId().longValue());
        assertEquals(7L, segundo.usuarioId().longValue());
        assertEquals("Sofia Martinez", segundo.nombre());
        assertEquals(EstadoParticipante.PENDIENTE, segundo.estado());
        assertEquals(PosicionJugador.DEFENSOR, segundo.posicionPreferida());
        assertFalse(segundo.organizador());
        assertEquals(CREACION.plusMinutes(7), segundo.createdAt());
        assertEquals(CREACION.plusMinutes(7), segundo.updatedAt());

        verify(participantes)
            .findByPartido_IdOrderByCreatedAtAscIdAsc(
                11L, PageRequest.of(0, 20)
            );
    }

    // 2
    @Test
    void filtrarPendientesSinAlterarContadores() {

        paginaFiltrada(
            EstadoParticipante.PENDIENTE,
            List.of(pSofia, pJuan),
            2L
        );

        var r = servicio.listar(
            organizador, 11L, EstadoParticipante.PENDIENTE, 0, 20
        );

        assertEquals(2L, r.totalElementos());

        assertEquals(
            List.of(13L, 14L),
            r.contenido().stream()
                .map(PartidoParticipanteListadoResponse::participanteId)
                .toList()
        );

        contadores(r);

        verify(participantes, never())
            .findByPartido_IdOrderByCreatedAtAscIdAsc(
                anyLong(), any()
            );
    }

    // 3
    @Test
    void filtrarAceptados() {

        paginaFiltrada(
            EstadoParticipante.ACEPTADO,
            List.of(pOrganizador),
            1L
        );

        var r = servicio.listar(
            organizador, 11L, EstadoParticipante.ACEPTADO, 0, 20
        );

        assertEquals(1L, r.totalElementos());
        assertTrue(r.contenido().get(0).organizador());
        contadores(r);
    }

    // 4
    @Test
    void rechazadosSinResultados() {

        paginaFiltrada(EstadoParticipante.RECHAZADO, List.of(), 0L);

        var r = servicio.listar(
            organizador, 11L, EstadoParticipante.RECHAZADO, 0, 20
        );

        assertTrue(r.contenido().isEmpty());
        assertEquals(0L, r.totalElementos());
        assertEquals(0, r.totalPaginas());
        contadores(r);
    }

    // 5
    @Test
    void segundaPagina() {

        paginaTodos(1, 2, List.of(pJuan), 3L);

        var r = servicio.listar(organizador, 11L, null, 1, 2);

        assertEquals(1, r.pagina());
        assertEquals(2, r.tamanio());
        assertEquals(3L, r.totalElementos());
        assertEquals(2, r.totalPaginas());
        assertFalse(r.primera());
        assertTrue(r.ultima());
        assertEquals(1, r.contenido().size());
        assertEquals(14L, r.contenido().get(0).participanteId().longValue());

        contadores(r);
    }

    // 6
    @Test
    void paginaFueraDelTotalDevuelveVacia() {

        paginaTodos(5, 2, List.of(), 3L);

        var r = servicio.listar(organizador, 11L, null, 5, 2);

        assertTrue(r.contenido().isEmpty());
        assertEquals(5, r.pagina());
        assertEquals(3L, r.totalElementos());
        assertEquals(2, r.totalPaginas());
        assertTrue(r.ultima());
    }

    // 7
    @Test
    void filtrosRetiradoYExpulsado() {

        for (var estado : List.of(
            EstadoParticipante.RETIRADO,
            EstadoParticipante.EXPULSADO
        )) {

            var fila = participante(
                20L, sofia, estado,
                PosicionJugador.DEFENSOR, CREACION
            );

            paginaFiltrada(estado, List.of(fila), 1L);

            var r = servicio.listar(organizador, 11L, estado, 0, 20);

            assertEquals(1L, r.totalElementos());
            assertEquals(estado, r.contenido().get(0).estado());

            contadores(r);

            verify(participantes)
                .findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                    11L, estado, PageRequest.of(0, 20)
                );
        }
    }

    // 8
    @Test
    void permiteConsultarHistoricoCancelado() {

        partido.setFecha(LocalDate.of(2020, 1, 1));
        partido.setEstado(EstadoPartido.CANCELADO);

        assertEquals(
            EstadoPartido.CANCELADO,
            listar().estadoPartido()
        );
    }

    // 9
    @Test
    void permiteConsultarCompleto() {

        partido.setEstado(EstadoPartido.COMPLETO);

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenReturn(2L);

        var r = listar();

        assertEquals(EstadoPartido.COMPLETO, r.estadoPartido());
        assertEquals(0L, r.cuposDisponibles());
    }

    // 10
    @Test
    void permiteConsultarVinculadoAReserva() {

        partido.setReserva(new Reserva());

        assertEquals(11L, listar().partidoId().longValue());
    }

    // 11
    @Test
    void disponibilidadNuncaNegativa() {

        when(participantes.countByPartido_IdAndEstado(
            11L, EstadoParticipante.ACEPTADO
        )).thenReturn(3L);

        var r = listar();

        assertEquals(3L, r.jugadoresAceptados());
        assertEquals(0L, r.cuposDisponibles());
    }

    // 12
    @Test
    void contenidoInmutable() {

        var r = listar();

        assertThrows(
            UnsupportedOperationException.class,
            () -> r.contenido().clear()
        );
    }

    // 13
    @Test
    void dtoSoloExponeCamposPermitidos() {

        var campos = Arrays.stream(
            PartidoParticipanteListadoResponse.class.getRecordComponents()
        ).map(RecordComponent::getName).toList();

        assertEquals(
            List.of(
                "participanteId",
                "usuarioId",
                "nombre",
                "estado",
                "posicionPreferida",
                "organizador",
                "createdAt",
                "updatedAt"
            ),
            campos
        );

        var camposPagina = Arrays.stream(
            PartidoParticipantePaginaResponse.class.getRecordComponents()
        ).map(RecordComponent::getName).toList();

        assertEquals(
            List.of(
                "partidoId", "version", "estadoPartido",
                "tipoInscripcion", "cuposTotales",
                "jugadoresAceptados", "solicitudesPendientes",
                "cuposDisponibles", "contenido",
                "pagina", "tamanio", "totalElementos",
                "totalPaginas", "primera", "ultima"
            ),
            camposPagina
        );

        assertTrue(Arrays.stream(
            PartidoParticipanteListadoResponse.class.getRecordComponents()
        ).noneMatch(c -> c.getType().equals(User.class)));
    }

    // 14
    @Test
    void sinSesion() {

        rechazo(null, 11L, 0, 20, HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(usuarios, partidos);
    }

    // 15
    @Test
    void sesionSinId() {

        rechazo(new User(), 11L, 0, 20, HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(usuarios, partidos);
    }

    // 16
    @Test
    void sesionConIdInvalido() {

        rechazo(
            usuario(0L, "Invalido"),
            11L, 0, 20, HttpStatus.UNAUTHORIZED
        );

        rechazo(
            usuario(-1L, "Invalido"),
            11L, 0, 20, HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(usuarios, partidos);
    }

    // 17
    @Test
    void usuarioYaNoExiste() {

        when(usuarios.findById(1L)).thenReturn(Optional.empty());

        rechazo(organizador, 11L, 0, 20, HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(partidos);
    }

    // 18
    @Test
    void usuarioSuspendidoEnBase() {

        User suspendido = mock(User.class);

        when(suspendido.isEnabled()).thenReturn(false);

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(suspendido));

        rechazo(organizador, 11L, 0, 20, HttpStatus.FORBIDDEN);

        verifyNoInteractions(partidos);
    }

    // 19
    @Test
    void usuarioAjenoNoPuedeConsultar() {

        rechazo(sofia, 11L, 0, 20, HttpStatus.FORBIDDEN);

        rechazo(juan, 11L, 0, 20, HttpStatus.FORBIDDEN);
    }

    // 20
    @Test
    void partidoInexistente() {

        when(partidos.findById(999L)).thenReturn(Optional.empty());

        rechazo(organizador, 999L, 0, 20, HttpStatus.NOT_FOUND);
    }

    // 21
    @Test
    void identificadorDePartidoInvalido() {

        rechazo(organizador, null, 0, 20, HttpStatus.BAD_REQUEST);
        rechazo(organizador, 0L, 0, 20, HttpStatus.BAD_REQUEST);
        rechazo(organizador, -1L, 0, 20, HttpStatus.BAD_REQUEST);

        verifyNoInteractions(partidos);
    }

    // 22
    @Test
    void paginaNegativa() {

        rechazo(organizador, 11L, -1, 20, HttpStatus.BAD_REQUEST);

        verifyNoInteractions(partidos);
    }

    // 23
    @Test
    void tamanioInvalido() {

        rechazo(organizador, 11L, 0, 0, HttpStatus.BAD_REQUEST);
        rechazo(organizador, 11L, 0, -1, HttpStatus.BAD_REQUEST);
        rechazo(organizador, 11L, 0, 51, HttpStatus.BAD_REQUEST);

        verifyNoInteractions(partidos);
    }

    // 24
    @Test
    void offsetExcedeLimiteEntero() {

        rechazo(
            organizador,
            11L,
            Integer.MAX_VALUE,
            50,
            HttpStatus.BAD_REQUEST
        );

        verifyNoInteractions(partidos);
    }

    // 25
    @Test
    void transaccionDeclaradaSoloLectura() throws Exception {

        var metodo = PartidoParticipanteGestionService.class.getMethod(
            "listar",
            User.class,
            Long.class,
            EstadoParticipante.class,
            int.class,
            int.class
        );

        Transactional tx = metodo.getAnnotation(Transactional.class);

        assertNotNull(tx);
        assertTrue(tx.readOnly());
        assertEquals(Isolation.REPEATABLE_READ, tx.isolation());
    }

    // 26
    @Test
    void controladorDelegaIdentidadYParametros() {

        var respuesta = listar();

        var servicioMock =
            mock(PartidoParticipanteGestionService.class);

        var controlador =
            new PartidoParticipanteGestionController(servicioMock);

        when(servicioMock.listar(
            organizador, 11L, EstadoParticipante.PENDIENTE, 1, 2
        )).thenReturn(respuesta);

        assertSame(
            respuesta,
            controlador.listar(
                organizador, 11L, EstadoParticipante.PENDIENTE, 1, 2
            )
        );

        verify(servicioMock).listar(
            organizador, 11L, EstadoParticipante.PENDIENTE, 1, 2
        );

        verifyNoMoreInteractions(servicioMock);
    }
}
