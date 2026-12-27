package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoIniciarRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoInicio14C2F2CTest {
    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;
    private PartidoInicioService servicio;
    private User organizador;
    private PartidoAbierto partido;
    private final LocalDate hoy = LocalDate.of(2026, 12, 5);
    private final Clock reloj = Clock.fixed(
        Instant.parse("2026-12-05T15:00:00Z"),
        ZoneId.of("America/Argentina/Buenos_Aires"));

    @BeforeEach
    void preparar() {
        partidos = mock(PartidoAbiertoRepository.class);
        participantes = mock(PartidoParticipanteRepository.class);
        eventos = mock(PartidoEventoRepository.class);
        usuarios = mock(UserRepository.class);
        organizador = mock(User.class);
        when(organizador.getId()).thenReturn(1L);
        when(organizador.getName()).thenReturn("Organizador");
        when(organizador.isEnabled()).thenReturn(true);
        when(usuarios.findById(1L)).thenReturn(Optional.of(organizador));

        Ciudad ciudad = mock(Ciudad.class);
        when(ciudad.getId()).thenReturn(1L);
        when(ciudad.getNombre()).thenReturn("Concordia");
        when(ciudad.getProvincia()).thenReturn("Entre Rios");

        partido = new PartidoAbierto();
        partido.setId(100L);
        partido.setVersion(2L);
        partido.setOrganizador(organizador);
        partido.setCiudad(ciudad);
        partido.setTitulo("Partido original");
        partido.setDescripcion("Descripcion original");
        partido.setUbicacion("Costanera");
        partido.setModalidad(ModalidadPartido.FUTBOL_5);
        partido.setEstado(EstadoPartido.ABIERTO);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setFecha(hoy);
        partido.setHoraInicio(LocalTime.of(12,0));
        partido.setHoraFin(LocalTime.of(23,0));
        partido.setCuposTotales(10);
        partido.setPrecioPorJugador(new BigDecimal("50.00"));
        when(partidos.findByIdForUpdate(100L)).thenReturn(Optional.of(partido));
        when(partidos.findById(100L)).thenReturn(Optional.of(partido));
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO))
            .thenReturn(1L);
        when(partidos.saveAndFlush(any(PartidoAbierto.class))).thenAnswer(inv -> {
            PartidoAbierto p = inv.getArgument(0);
            // Simulacion del incremento de version; no es una prueba JPA.
            p.setVersion(p.getVersion() + 1L);
            return p;
        });
        servicio = new PartidoInicioService(
            partidos, participantes, eventos, usuarios, reloj);
    }

    private PartidoIniciarRequest normal() {
        return new PartidoIniciarRequest(2L, true);
    }

    private void rechazar(User usuario, Long id, PartidoIniciarRequest datos,
                          HttpStatus estado) {
        EstadoPartido estadoOriginal = partido.getEstado();
        Long versionOriginal = partido.getVersion();
        ApiException error = assertThrows(ApiException.class,
            () -> servicio.iniciar(usuario, id, datos));
        assertEquals(estado, error.getStatus());
        assertEquals(estadoOriginal, partido.getEstado());
        assertEquals(versionOriginal, partido.getVersion());
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verifyNoInteractions(eventos);
    }

    private User otroUsuario() {
        User otro = mock(User.class);
        when(otro.getId()).thenReturn(4L);
        when(otro.isEnabled()).thenReturn(true);
        when(usuarios.findById(4L)).thenReturn(Optional.of(otro));
        return otro;
    }

    private PartidoEvento eventoUnico() {
        ArgumentCaptor<PartidoEvento> captor = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos, times(1)).saveAndFlush(captor.capture());
        return captor.getValue();
    }


    @Test void sinAutenticacion() {

        rechazar(null,100L,normal(),HttpStatus.UNAUTHORIZED);
    }

    @Test void identidadNula() {
        when(organizador.getId()).thenReturn((Long)null);
        rechazar(organizador,100L,normal(),HttpStatus.UNAUTHORIZED);
    }

    @Test void suspendido() {
        when(organizador.isEnabled()).thenReturn(false);
        rechazar(organizador,100L,normal(),HttpStatus.FORBIDDEN);
    }

    @Test void eliminado() {
        when(usuarios.findById(1L)).thenReturn(Optional.empty());
        rechazar(organizador,100L,normal(),HttpStatus.FORBIDDEN);
    }

    @Test void ajeno() {

        rechazar(otroUsuario(),100L,normal(),HttpStatus.FORBIDDEN);
    }

    @Test void idInvalido() {

        rechazar(organizador,0L,normal(),HttpStatus.BAD_REQUEST);
    }

    @Test void inexistente() {

        rechazar(organizador,999L,normal(),HttpStatus.NOT_FOUND);
    }

    @Test void solicitudNula() {

        rechazar(organizador,100L,null,HttpStatus.BAD_REQUEST);
    }

    @Test void confirmacionFalsa() {

        rechazar(organizador,100L,new PartidoIniciarRequest(2L,false),HttpStatus.BAD_REQUEST);
    }

    @Test void versionNula() {

        rechazar(organizador,100L,new PartidoIniciarRequest(null,true),HttpStatus.BAD_REQUEST);
    }

    @Test void versionNegativa() {

        rechazar(organizador,100L,new PartidoIniciarRequest(-1L,true),HttpStatus.BAD_REQUEST);
    }

    @Test void versionAntigua() {

        rechazar(organizador,100L,new PartidoIniciarRequest(1L,true),HttpStatus.CONFLICT);
    }

    @Test void anticipado() {
        partido.setHoraInicio(LocalTime.of(12,1));
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void horarioFinal() {
        partido.setHoraFin(LocalTime.NOON);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void reserva() {
        partido.setReserva(mock(Reserva.class));
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    private static final PageRequest LOTE = PageRequest.of(0, 100);

    private PartidoParticipante solicitud(long idUsuario) {
        User jugador = new User();
        jugador.setId(idUsuario);
        PartidoParticipante s = new PartidoParticipante();
        s.setPartido(partido);
        s.setUsuario(jugador);
        s.setEstado(EstadoParticipante.PENDIENTE);
        return s;
    }

    private void pagina(List<PartidoParticipante> filas, long antes, long despues) {
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.PENDIENTE))
            .thenReturn(antes, despues);
        when(participantes.findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                100L, EstadoParticipante.PENDIENTE, LOTE))
            .thenReturn(new PageImpl<>(filas));
    }

    private void inicioConRechazos(List<PartidoParticipante> filas, long aceptados) {
        var r = servicio.iniciar(organizador, 100L, normal());
        assertEquals(EstadoPartido.EN_CURSO, r.partido().estado());
        assertEquals(3L, r.version());
        assertEquals(aceptados, r.partido().jugadoresAceptados());
        assertEquals(10L - aceptados, r.partido().cuposDisponibles());
        verify(partidos).saveAndFlush(partido);
        verify(participantes, times(2)).countByPartido_IdAndEstado(100L, EstadoParticipante.PENDIENTE);
        var guardadas = ArgumentCaptor.forClass(PartidoParticipante.class);
        verify(participantes, times(filas.size())).saveAndFlush(guardadas.capture());
        var auditoria = ArgumentCaptor.forClass(PartidoEvento.class);
        verify(eventos, times(filas.size() + 1)).saveAndFlush(auditoria.capture());
        var cambios = guardadas.getAllValues();
        var historial = auditoria.getAllValues();
        for (int i = 0; i < filas.size(); i++) {
            var s = filas.get(i);
            assertSame(s, cambios.get(i));
            assertEquals(EstadoParticipante.RECHAZADO, s.getEstado());
            var e = historial.get(i);
            assertSame(partido, e.getPartido());
            assertSame(organizador, e.getActor());
            assertSame(s.getUsuario(), e.getUsuarioAfectado());
            assertEquals(TipoEventoPartido.PARTICIPANTE_RECHAZADO, e.getTipoEvento());
            assertEquals("Solicitud rechazada automaticamente al iniciar el partido", e.getDetalle());
        }
        var inicio = historial.getLast();
        assertEquals(TipoEventoPartido.PARTIDO_INICIADO, inicio.getTipoEvento());
        assertSame(partido, inicio.getPartido());
        assertSame(organizador, inicio.getActor());
        assertNull(inicio.getUsuarioAfectado());
    }

    @Test void unaPendienteSeRechazaYNoSeDuplicaAlReintentar() {
        var filas = List.of(solicitud(7L));
        pagina(filas, 1L, 0L);
        inicioConRechazos(filas, 1L);
        var error = assertThrows(ApiException.class,
            () -> servicio.iniciar(organizador, 100L, new PartidoIniciarRequest(3L, true)));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(eventos, times(2)).saveAndFlush(any(PartidoEvento.class));
        verify(participantes).saveAndFlush(any(PartidoParticipante.class));
        verify(partidos).saveAndFlush(partido);
    }

    @Test void completoConDosPendientesConservaLosAceptados() {
        partido.setEstado(EstadoPartido.COMPLETO);
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO))
            .thenReturn(10L);
        var filas = List.of(solicitud(7L), solicitud(8L));
        pagina(filas, 2L, 0L);
        inicioConRechazos(filas, 10L);
    }

    @Test void cientoUnaPendientesSinSaltarLaUltima() {
        var filas = LongStream.rangeClosed(10L, 110L).mapToObj(this::solicitud).toList();
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.PENDIENTE))
            .thenReturn(101L, 0L);
        when(participantes.findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                100L, EstadoParticipante.PENDIENTE, LOTE))
            .thenReturn(new PageImpl<>(filas.subList(0, 100), LOTE, 101L))
            .thenReturn(new PageImpl<>(filas.subList(100, 101), LOTE, 1L));
        inicioConRechazos(filas, 1L);
        verify(participantes, times(2)).findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
            100L, EstadoParticipante.PENDIENTE, LOTE);
    }

    private void inconsistenciaSinEscrituras() {
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
        verify(participantes, never()).saveAndFlush(any(PartidoParticipante.class));
    }

    @Test void conteoPositivoSinSolicitudesDevuelveConflicto() {
        pagina(List.of(), 1L, 0L);
        inconsistenciaSinEscrituras();
    }

    @Test void conteoNegativoDevuelveConflicto() {
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.PENDIENTE))
            .thenReturn(-1L);
        inconsistenciaSinEscrituras();
    }

    @Test void nuncaRechazaAlOrganizador() {
        var s = solicitud(1L);
        pagina(List.of(s), 1L, 0L);
        inconsistenciaSinEscrituras();
        assertEquals(EstadoParticipante.PENDIENTE, s.getEstado());
    }

    @Test void nuncaRechazaUnaSolicitudDeOtroPartido() {
        var s = solicitud(7L);
        PartidoAbierto otro = new PartidoAbierto();
        otro.setId(101L);
        s.setPartido(otro);
        pagina(List.of(s), 1L, 0L);
        inconsistenciaSinEscrituras();
        assertEquals(EstadoParticipante.PENDIENTE, s.getEstado());
    }

    @Test void nuncaRechazaUnaSolicitudAceptada() {
        var s = solicitud(7L);
        s.setEstado(EstadoParticipante.ACEPTADO);
        pagina(List.of(s), 1L, 0L);
        inconsistenciaSinEscrituras();
        assertEquals(EstadoParticipante.ACEPTADO, s.getEstado());
    }

    @Test void pendientesRestantesImpidenElInicio() {
        pagina(List.of(solicitud(7L)), 1L, 1L);
        var error = assertThrows(ApiException.class,
            () -> servicio.iniciar(organizador, 100L, normal()));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        assertEquals(EstadoPartido.ABIERTO, partido.getEstado());
        assertEquals(TipoEventoPartido.PARTICIPANTE_RECHAZADO, eventoUnico().getTipoEvento());
    }

    @Test void falloDeAuditoriaDelRechazoInterrumpeElInicio() {
        pagina(List.of(solicitud(7L)), 1L, 0L);
        var fallo = new IllegalStateException("Error al registrar el rechazo");
        when(eventos.saveAndFlush(any(PartidoEvento.class))).thenThrow(fallo);
        assertSame(fallo, assertThrows(IllegalStateException.class,
            () -> servicio.iniciar(organizador, 100L, normal())));
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        assertEquals(EstadoPartido.ABIERTO, partido.getEstado());
        assertEquals(TipoEventoPartido.PARTICIPANTE_RECHAZADO, eventoUnico().getTipoEvento());
    }

    @Test void versionAntiguaNoProcesaLasPendientes() {
        var s = solicitud(7L);
        pagina(List.of(s), 1L, 0L);
        rechazar(organizador, 100L, new PartidoIniciarRequest(1L, true), HttpStatus.CONFLICT);
        verifyNoInteractions(participantes);
        assertEquals(EstadoParticipante.PENDIENTE, s.getEstado());
    }

    @Test void cuposExcedidos() {
        when(participantes.countByPartido_IdAndEstado(100L,EstadoParticipante.ACEPTADO)).thenReturn(11L);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void completoInconsistente() {
        partido.setEstado(EstadoPartido.COMPLETO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoCANCELADO() {
        partido.setEstado(EstadoPartido.CANCELADO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoEN_CURSO() {
        partido.setEstado(EstadoPartido.EN_CURSO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoFINALIZADO() {
        partido.setEstado(EstadoPartido.FINALIZADO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void informaUnaPlazaLibreConDosAceptadosDeTres() {
        partido.setCuposTotales(3);
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO))
            .thenReturn(2L);
        var r = servicio.iniciar(organizador, 100L, normal()).partido();
        assertEquals(EstadoPartido.EN_CURSO, r.estado());
        assertEquals(3, r.cuposTotales());
        assertEquals(2L, r.jugadoresAceptados());
        assertEquals(1L, r.cuposDisponibles());
    }

    @Test void iniciaAbierto() {
        var r = servicio.iniciar(organizador,100L,normal());
        assertEquals(EstadoPartido.EN_CURSO,r.partido().estado());
        assertEquals(3L,r.version());
        assertEquals(1L,r.partido().jugadoresAceptados());
        assertEquals(9L,r.partido().cuposDisponibles());
        assertFalse(r.puedeEditar());
        assertFalse(r.puedeCancelar());
        var e = eventoUnico();
        assertSame(partido,e.getPartido());
        assertSame(organizador,e.getActor());
        assertEquals(TipoEventoPartido.PARTIDO_INICIADO,e.getTipoEvento());
        assertNull(e.getUsuarioAfectado());
        InOrder orden = inOrder(partidos,eventos);
        orden.verify(partidos).findByIdForUpdate(100L);
        orden.verify(partidos).saveAndFlush(partido);
        orden.verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }
    @Test void iniciaCompleto() {
        partido.setEstado(EstadoPartido.COMPLETO);
        when(participantes.countByPartido_IdAndEstado(100L,EstadoParticipante.ACEPTADO)).thenReturn(10L);
        assertEquals(EstadoPartido.EN_CURSO,servicio.iniciar(organizador,100L,normal()).partido().estado());
        eventoUnico();
    }
    @Test void repetidoNoDuplica() {
        servicio.iniciar(organizador,100L,normal());
        var e = assertThrows(ApiException.class,()->servicio.iniciar(organizador,100L,new PartidoIniciarRequest(3L,true)));
        assertEquals(HttpStatus.CONFLICT,e.getStatus());
        verify(partidos,times(1)).saveAndFlush(partido);
        eventoUnico();
    }
    @Test void errorAuditoriaSePropaga() {
        when(eventos.saveAndFlush(any(PartidoEvento.class))).thenThrow(new IllegalStateException("Fallo simulado"));
        assertThrows(IllegalStateException.class,()->servicio.iniciar(organizador,100L,normal()));
        verify(partidos).saveAndFlush(partido);
    }
}
