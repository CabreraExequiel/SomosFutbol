package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoFinalizarRequest;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoFinalizacion14C2F3BTest {
    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;
    private PartidoFinalizacionService servicio;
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
        partido.setEstado(EstadoPartido.EN_CURSO);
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
        servicio = new PartidoFinalizacionService(
            partidos, participantes, eventos, usuarios, reloj);
    }

    private PartidoFinalizarRequest normal() {
        return new PartidoFinalizarRequest(2L, true);
    }

    private void rechazar(User usuario, Long id, PartidoFinalizarRequest datos,
                          HttpStatus estado) {
        EstadoPartido estadoOriginal = partido.getEstado();
        Long versionOriginal = partido.getVersion();
        ApiException error = assertThrows(ApiException.class,
            () -> servicio.finalizar(usuario, id, datos));
        assertEquals(estado, error.getStatus());
        if (estado == HttpStatus.UNAUTHORIZED) {
            assertEquals("Debes iniciar sesion.", error.getMessage());
        }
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

        rechazar(organizador,100L,new PartidoFinalizarRequest(2L,false),HttpStatus.BAD_REQUEST);
    }

    @Test void versionNula() {

        rechazar(organizador,100L,new PartidoFinalizarRequest(null,true),HttpStatus.BAD_REQUEST);
    }

    @Test void versionNegativa() {

        rechazar(organizador,100L,new PartidoFinalizarRequest(-1L,true),HttpStatus.BAD_REQUEST);
    }

    @Test void versionAntigua() {

        rechazar(organizador,100L,new PartidoFinalizarRequest(1L,true),HttpStatus.CONFLICT);
    }

    @Test void anticipado() {
        partido.setHoraInicio(LocalTime.of(12,1));
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void finalizaEnHorarioFinal() {
        partido.setHoraFin(LocalTime.NOON);
        assertEquals(EstadoPartido.FINALIZADO, servicio.finalizar(organizador,100L,normal()).partido().estado());
        eventoUnico();
    }

    @Test void reserva() {
        partido.setReserva(mock(Reserva.class));
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void pendientes() {
        when(participantes.countByPartido_IdAndEstado(100L,EstadoParticipante.PENDIENTE)).thenReturn(1L);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void cuposExcedidos() {
        when(participantes.countByPartido_IdAndEstado(100L,EstadoParticipante.ACEPTADO)).thenReturn(11L);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoCOMPLETO() {
        partido.setEstado(EstadoPartido.COMPLETO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoCANCELADO() {
        partido.setEstado(EstadoPartido.CANCELADO);
        rechazar(organizador,100L,normal(),HttpStatus.CONFLICT);
    }

    @Test void estadoABIERTO() {
        partido.setEstado(EstadoPartido.ABIERTO);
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
        var r = servicio.finalizar(organizador, 100L, normal()).partido();
        assertEquals(EstadoPartido.FINALIZADO, r.estado());
        assertEquals(3, r.cuposTotales());
        assertEquals(2L, r.jugadoresAceptados());
        assertEquals(1L, r.cuposDisponibles());
    }

    @Test void finalizaEnCurso() {
        var r = servicio.finalizar(organizador,100L,normal());
        assertEquals(EstadoPartido.FINALIZADO,r.partido().estado());
        assertEquals(3L,r.version());
        assertEquals(1L,r.partido().jugadoresAceptados());
        assertEquals(9L,r.partido().cuposDisponibles());
        assertFalse(r.puedeEditar());
        assertFalse(r.puedeCancelar());
        var e = eventoUnico();
        assertSame(partido,e.getPartido());
        assertSame(organizador,e.getActor());
        assertEquals(TipoEventoPartido.PARTIDO_FINALIZADO,e.getTipoEvento());
        assertNull(e.getUsuarioAfectado());
        assertEquals("Partido finalizado por el organizador", e.getDetalle());
        assertEquals("Partido original", r.partido().titulo());
        InOrder orden = inOrder(partidos,eventos);
        orden.verify(partidos).findByIdForUpdate(100L);
        orden.verify(partidos).saveAndFlush(partido);
        orden.verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }
    @Test void finalizaDespuesDelHorario() {
        partido.setFecha(hoy.minusDays(1));
        when(participantes.countByPartido_IdAndEstado(100L,EstadoParticipante.ACEPTADO)).thenReturn(10L);
        assertEquals(EstadoPartido.FINALIZADO,servicio.finalizar(organizador,100L,normal()).partido().estado());
        eventoUnico();
    }
    @Test void repetidoNoDuplica() {
        servicio.finalizar(organizador,100L,normal());
        var e = assertThrows(ApiException.class,()->servicio.finalizar(organizador,100L,new PartidoFinalizarRequest(3L,true)));
        assertEquals(HttpStatus.CONFLICT,e.getStatus());
        verify(partidos,times(1)).saveAndFlush(partido);
        eventoUnico();
    }
    @Test void errorAuditoriaSePropaga() {
        when(eventos.saveAndFlush(any(PartidoEvento.class))).thenThrow(new IllegalStateException("Fallo simulado"));
        assertThrows(IllegalStateException.class,()->servicio.finalizar(organizador,100L,normal()));
        verify(partidos).saveAndFlush(partido);
        verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }
}
