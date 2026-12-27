package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoCancelarRequest;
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

class PartidoCancelacion14C2D3BTest {
    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;
    private PartidoCancelacionService servicio;
    private PartidoEdicionService edicion;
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
        partido.setFecha(hoy.plusDays(2));
        partido.setHoraInicio(LocalTime.of(20,0));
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
        servicio = new PartidoCancelacionService(
            partidos, participantes, eventos, usuarios, reloj);
        edicion = new PartidoEdicionService(
            partidos, participantes, eventos, usuarios,
            mock(CiudadRepository.class), reloj);
    }

    private PartidoCancelarRequest normal() {
        return new PartidoCancelarRequest(2L, true, null);
    }

    private void rechazar(User usuario, Long id, PartidoCancelarRequest datos,
                          HttpStatus estado) {
        EstadoPartido estadoOriginal = partido.getEstado();
        Long versionOriginal = partido.getVersion();
        ApiException error = assertThrows(ApiException.class,
            () -> servicio.cancelar(usuario, id, datos));
        assertEquals(estado, error.getStatus());
        assertEquals(estadoOriginal, partido.getEstado());
        assertEquals(versionOriginal, partido.getVersion());
        verify(partidos, never()).saveAndFlush(any(PartidoAbierto.class));
        verifyNoInteractions(eventos, participantes);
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

    @Test
    void sinAutenticacion() {
        rechazar(null, 100L, normal(), HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(usuarios, partidos);
    }

    @Test
    void identidadNula() {
        User u = mock(User.class);
        when(u.getId()).thenReturn((Long) null);
        rechazar(u, 100L, normal(), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void identidadCero() {
        User u = mock(User.class);
        when(u.getId()).thenReturn(0L);
        rechazar(u, 100L, normal(), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void identidadNegativa() {
        User u = mock(User.class);
        when(u.getId()).thenReturn(-1L);
        rechazar(u, 100L, normal(), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void principalSuspendido() {
        when(organizador.isEnabled()).thenReturn(false);
        rechazar(organizador, 100L, normal(), HttpStatus.FORBIDDEN);
    }

    @Test
    void usuarioEliminado() {
        when(usuarios.findById(1L)).thenReturn(Optional.empty());
        rechazar(organizador, 100L, normal(), HttpStatus.FORBIDDEN);
    }

    @Test
    void usuarioSuspendidoEnBase() {
        User suspendido = mock(User.class);
        when(suspendido.isEnabled()).thenReturn(false);
        when(usuarios.findById(1L)).thenReturn(Optional.of(suspendido));
        rechazar(organizador, 100L, normal(), HttpStatus.FORBIDDEN);
    }

    @Test
    void partidoAjenoVersionVigente() {
        rechazar(otroUsuario(), 100L, normal(), HttpStatus.FORBIDDEN);
    }

    @Test
    void partidoAjenoVersionAntigua() {
        rechazar(otroUsuario(), 100L, new PartidoCancelarRequest(0L,true,null), HttpStatus.FORBIDDEN);
    }

    @Test
    void idNulo() {
        rechazar(organizador, null, normal(), HttpStatus.BAD_REQUEST);
    }

    @Test
    void idCero() {
        rechazar(organizador, 0L, normal(), HttpStatus.BAD_REQUEST);
    }

    @Test
    void idNegativo() {
        rechazar(organizador, -1L, normal(), HttpStatus.BAD_REQUEST);
    }

    @Test
    void partidoInexistente() {
        when(partidos.findByIdForUpdate(999L)).thenReturn(Optional.empty());
        rechazar(organizador, 999L, normal(), HttpStatus.NOT_FOUND);
    }

    @Test
    void solicitudNula() {
        rechazar(organizador, 100L, null, HttpStatus.BAD_REQUEST);
    }

    @Test
    void confirmacionNula() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(2L,null,null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void confirmacionFalsa() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(2L,false,null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void versionNula() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(null,true,null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void versionNegativa() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(-1L,true,null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void motivoExcesivo() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(2L,true,"x".repeat(501)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void versionAntigua() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(1L,true,null), HttpStatus.CONFLICT);
    }

    @Test
    void versionFutura() {
        rechazar(organizador, 100L, new PartidoCancelarRequest(3L,true,null), HttpStatus.CONFLICT);
    }

    @Test
    void estadoCANCELADO() {
        partido.setEstado(EstadoPartido.CANCELADO);
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void estadoEN_CURSO() {
        partido.setEstado(EstadoPartido.EN_CURSO);
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void estadoFINALIZADO() {
        partido.setEstado(EstadoPartido.FINALIZADO);
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void inicioPasado() {
        partido.setFecha(hoy.minusDays(1));
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void inicioExacto() {
        partido.setFecha(hoy);
        partido.setHoraInicio(LocalTime.NOON);
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void inicioSuperadoMismoDia() {
        partido.setFecha(hoy);
        partido.setHoraInicio(LocalTime.of(11,59));
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void vinculadoAReserva() {
        partido.setReserva(mock(Reserva.class));
        rechazar(organizador, 100L, normal(), HttpStatus.CONFLICT);
    }

    @Test
    void cancelaAbiertoYConservaDatos() {
        var r = servicio.cancelar(organizador, 100L, normal());
        assertEquals(EstadoPartido.CANCELADO, r.partido().estado());
        assertEquals(3L, r.version());
        assertFalse(r.puedeEditar());
        assertFalse(r.puedeCancelar());
        assertNotNull(r.motivoNoEditable());
        assertEquals(100L, r.partido().id());
        assertEquals(1L, r.partido().organizadorId());
        assertEquals("Partido original", r.partido().titulo());
        assertEquals("Descripcion original", r.partido().descripcion());
        assertEquals("Costanera", r.partido().ubicacion());
        assertEquals(ModalidadPartido.FUTBOL_5, r.partido().modalidad());
        assertEquals(TipoInscripcionPartido.APROBACION, r.partido().tipoInscripcion());
        assertEquals(hoy.plusDays(2), r.partido().fecha());
        assertEquals(LocalTime.of(20,0), r.partido().horaInicio());
        assertEquals(LocalTime.of(23,0), r.partido().horaFin());
        assertEquals(10, r.partido().cuposTotales());
        assertEquals(1L, r.partido().jugadoresAceptados());
        assertEquals(9L, r.partido().cuposDisponibles());
        assertEquals(new BigDecimal("50.00"), r.partido().precioPorJugador());
        assertFalse(r.partido().vinculadoAReserva());
        verify(partidos).saveAndFlush(partido);
        verify(participantes).countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO);
        verifyNoMoreInteractions(participantes);
        PartidoEvento e = eventoUnico();
        assertSame(partido, e.getPartido());
        assertSame(organizador, e.getActor());
        assertNull(e.getUsuarioAfectado());
        assertEquals(TipoEventoPartido.PARTIDO_CANCELADO, e.getTipoEvento());
        assertEquals("Partido cancelado por el organizador", e.getDetalle());
    }

    @Test
    void cancelaCompletoSinEliminarParticipantes() {
        partido.setEstado(EstadoPartido.COMPLETO);
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO)).thenReturn(10L);
        var r = servicio.cancelar(organizador, 100L, normal());
        assertEquals(EstadoPartido.CANCELADO, r.partido().estado());
        assertEquals(10L, r.partido().jugadoresAceptados());
        assertEquals(0L, r.partido().cuposDisponibles());
        verify(participantes).countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO);
        verifyNoMoreInteractions(participantes);
        eventoUnico();
    }

    @Test
    void cancelaSinParticipantes() {
        when(participantes.countByPartido_IdAndEstado(100L, EstadoParticipante.ACEPTADO)).thenReturn(0L);
        var r = servicio.cancelar(organizador, 100L, normal());
        assertEquals(0L, r.partido().jugadoresAceptados());
        assertEquals(10L, r.partido().cuposDisponibles());
        assertEquals(EstadoPartido.CANCELADO, r.partido().estado());
    }

    @Test
    void motivoNormalizado() {
        servicio.cancelar(organizador, 100L, new PartidoCancelarRequest(2L,true,"  Lluvia  "));
        assertEquals("Partido cancelado por el organizador. Motivo: Lluvia", eventoUnico().getDetalle());
    }

    @Test
    void motivoEnBlanco() {
        servicio.cancelar(organizador, 100L, new PartidoCancelarRequest(2L,true,"   "));
        assertEquals("Partido cancelado por el organizador", eventoUnico().getDetalle());
    }

    @Test
    void motivoMaximo() {
        String motivo = "x".repeat(500);
        servicio.cancelar(organizador, 100L, new PartidoCancelarRequest(2L,true,motivo));
        assertEquals("Partido cancelado por el organizador. Motivo: " + motivo, eventoUnico().getDetalle());
    }

    @Test
    void cancelaMismoDiaAntesDelInicio() {
        partido.setFecha(hoy);
        partido.setHoraInicio(LocalTime.of(12,1));
        assertEquals(EstadoPartido.CANCELADO, servicio.cancelar(organizador,100L,normal()).partido().estado());
    }

    @Test
    void cancelacionRepetidaNoDuplicaEvento() {
        servicio.cancelar(organizador,100L,normal());
        ApiException error = assertThrows(ApiException.class,
            () -> servicio.cancelar(organizador,100L,new PartidoCancelarRequest(3L,true,null)));
        assertEquals(HttpStatus.CONFLICT,error.getStatus());
        assertEquals(3L,partido.getVersion());
        verify(partidos,times(1)).saveAndFlush(partido);
        eventoUnico();
    }

    @Test
    void ordenBloqueoGuardadoAuditoria() {
        servicio.cancelar(organizador,100L,normal());
        InOrder orden = inOrder(partidos, participantes, eventos);
        orden.verify(partidos).findByIdForUpdate(100L);
        orden.verify(participantes).countByPartido_IdAndEstado(100L,EstadoParticipante.ACEPTADO);
        orden.verify(partidos).saveAndFlush(partido);
        orden.verify(eventos).saveAndFlush(any(PartidoEvento.class));
    }

    @Test
    void administracionPermiteCancelarFuturo() {
        var r = edicion.consultar(organizador,100L);
        assertTrue(r.puedeCancelar());
        assertTrue(r.puedeEditar());
        verifyNoInteractions(eventos);
    }

    @Test
    void administracionBloqueaCancelado() {
        partido.setEstado(EstadoPartido.CANCELADO);
        var r = edicion.consultar(organizador,100L);
        assertFalse(r.puedeCancelar());
        assertFalse(r.puedeEditar());
    }

    @Test
    void administracionBloqueaInicioAlcanzado() {
        partido.setFecha(hoy);
        partido.setHoraInicio(LocalTime.NOON);
        assertFalse(edicion.consultar(organizador,100L).puedeCancelar());
    }

    @Test
    void administracionBloqueaVinculado() {
        partido.setReserva(mock(Reserva.class));
        assertFalse(edicion.consultar(organizador,100L).puedeCancelar());
    }

    @Test
    void errorAuditoriaSePropaga() {
        when(eventos.saveAndFlush(any(PartidoEvento.class))).thenThrow(new IllegalStateException("Fallo simulado"));
        assertThrows(IllegalStateException.class, () -> servicio.cancelar(organizador,100L,normal()));
        verify(partidos).saveAndFlush(partido);
        verify(eventos).saveAndFlush(any(PartidoEvento.class));
        // La prueba Mockito no demuestra rollback de la transaccion real.
    }
}
