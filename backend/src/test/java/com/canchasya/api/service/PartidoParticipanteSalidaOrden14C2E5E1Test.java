package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoInscripcionRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Contrato y ordenes serializados con estado compartido; NO prueba locks de MariaDB.
class PartidoParticipanteSalidaOrden14C2E5E1Test {
    private final PartidoAbiertoRepository partidos = mock(PartidoAbiertoRepository.class);
    private final PartidoParticipanteRepository participantes = mock(PartidoParticipanteRepository.class);
    private final PartidoEventoRepository eventos = mock(PartidoEventoRepository.class);
    private final UserRepository usuarios = mock(UserRepository.class);
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private final PartidoParticipanteRetiroService retiro = new PartidoParticipanteRetiroService(partidos, participantes, eventos, usuarios, reloj);
    private final PartidoParticipanteExpulsionService expulsion = new PartidoParticipanteExpulsionService(partidos, participantes, eventos, usuarios, reloj);
    private final PartidoParticipanteDecisionService decision = new PartidoParticipanteDecisionService(partidos, participantes, eventos, usuarios, reloj);
    private final PartidoInscripcionService inscripcion = new PartidoInscripcionService(partidos, participantes, eventos, usuarios, reloj);
    private final User organizador = mock(User.class), jugador = mock(User.class), otro = mock(User.class);
    private final PartidoAbierto partido = new PartidoAbierto();
    private final PartidoParticipante a = new PartidoParticipante(), b = new PartidoParticipante();
    private final List<TipoEventoPartido> historial = new ArrayList<>();

    @BeforeEach void preparar() {
        usuario(organizador, 1L); usuario(jugador, 2L); usuario(otro, 3L);
        partido.setId(10L); partido.setOrganizador(organizador);
        partido.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        partido.setFecha(LocalDate.now(reloj).plusDays(1)); partido.setHoraInicio(LocalTime.NOON);
        partido.setCuposTotales(2); partido.setVersion(5L);
        partido.setUpdatedAt(LocalDateTime.of(2026,12,12,12,0));
        prepararParticipante(a, 20L, jugador); prepararParticipante(b, 21L, otro);
        estados(EstadoParticipante.ACEPTADO, EstadoParticipante.ACEPTADO);
        when(partidos.findByIdForUpdate(10L)).thenReturn(Optional.of(partido));
        when(participantes.findById(20L)).thenReturn(Optional.of(a));
        when(participantes.findById(21L)).thenReturn(Optional.of(b));
        when(participantes.findByPartido_IdAndUsuario_Id(10L,2L)).thenReturn(Optional.of(a));
        when(participantes.findByPartido_IdAndUsuario_Id(10L,3L)).thenReturn(Optional.of(b));
        when(participantes.countByPartido_IdAndEstado(eq(10L),any(EstadoParticipante.class)))
            .thenAnswer(i -> contar(i.getArgument(1)));
        when(participantes.saveAndFlush(any(PartidoParticipante.class))).thenAnswer(i -> i.getArgument(0));
        // Version simulada; Hibernate y la concurrencia real se verificaran por separado.
        when(partidos.saveAndFlush(any(PartidoAbierto.class))).thenAnswer(i -> {
            PartidoAbierto p = i.getArgument(0); p.setVersion(p.getVersion()+1); return p;
        });
        when(eventos.saveAndFlush(any(PartidoEvento.class))).thenAnswer(i -> {
            PartidoEvento e = i.getArgument(0); historial.add(e.getTipoEvento()); return e;
        });
    }
    private void usuario(User u, Long id) {
        when(u.getId()).thenReturn(id); when(u.isEnabled()).thenReturn(true);
        when(usuarios.findById(id)).thenReturn(Optional.of(u));
    }
    private void prepararParticipante(PartidoParticipante p, Long id, User u) {
        p.setId(id); p.setPartido(partido); p.setUsuario(u); p.setPosicionPreferida(PosicionJugador.DEFENSOR);
    }
    private long contar(EstadoParticipante estado) {
        return List.of(a,b).stream().filter(p -> p.getEstado() == estado).count();
    }
    private void estados(EstadoParticipante x, EstadoParticipante y) {
        a.setEstado(x); b.setEstado(y);
        partido.setEstado(contar(EstadoParticipante.ACEPTADO)==partido.getCuposTotales() ? EstadoPartido.COMPLETO : EstadoPartido.ABIERTO);
    }
    private void finalEstado(EstadoParticipante x, EstadoParticipante y, long version, TipoEventoPartido... tipos) {
        assertEquals(x,a.getEstado()); assertEquals(y,b.getEstado());
        long aceptados = contar(EstadoParticipante.ACEPTADO);
        assertTrue(aceptados<=partido.getCuposTotales());
        assertEquals(aceptados==partido.getCuposTotales()?EstadoPartido.COMPLETO:EstadoPartido.ABIERTO,partido.getEstado());
        assertEquals(version,partido.getVersion().longValue());
        assertEquals(List.of(tipos),historial);
        verify(partidos,times((int)(version-5))).saveAndFlush(partido);
        verify(participantes,times((int)(version-5))).saveAndFlush(any(PartidoParticipante.class));
    }
    private void tx(Class<?> tipo,String metodo,Class<?>... args) throws Exception {
        var t = tipo.getMethod(metodo,args).getAnnotation(Transactional.class);
        assertNotNull(t); assertEquals(Isolation.READ_COMMITTED,t.isolation()); assertFalse(t.readOnly());
    }
    @Test void contratoBloqueoSql() throws Exception {
        var q = PartidoAbiertoRepository.class.getMethod("findByIdForUpdate",Long.class).getAnnotation(Query.class);
        assertNotNull(q); assertTrue(q.nativeQuery());
        assertEquals("SELECT * FROM partidos_abiertos WHERE id = :id FOR UPDATE",q.value());
    }
    @Test void contratoTransaccionalCompartido() throws Exception {
        tx(PartidoParticipanteRetiroService.class,"retirar",User.class,Long.class);
        tx(PartidoParticipanteExpulsionService.class,"expulsar",User.class,Long.class,Long.class);
        tx(PartidoParticipanteDecisionService.class,"aceptar",User.class,Long.class,Long.class);
        tx(PartidoParticipanteDecisionService.class,"rechazar",User.class,Long.class,Long.class);
        tx(PartidoInscripcionService.class,"inscribir",User.class,Long.class,PartidoInscripcionRequest.class);
    }
    @Test void retiroAntesDeExpulsion() {
        retiro.retirar(jugador,10L);
        assertThrows(ApiException.class,()->expulsion.expulsar(organizador,10L,20L));
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void expulsionAntesDeRetiro() {
        expulsion.expulsar(organizador,10L,20L);
        assertThrows(ApiException.class,()->retiro.retirar(jugador,10L));
        finalEstado(EstadoParticipante.EXPULSADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_EXPULSADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void retiroDuplicado() {
        retiro.retirar(jugador,10L); assertThrows(ApiException.class,()->retiro.retirar(jugador,10L));
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void expulsionDuplicada() {
        expulsion.expulsar(organizador,10L,20L); assertThrows(ApiException.class,()->expulsion.expulsar(organizador,10L,20L));
        finalEstado(EstadoParticipante.EXPULSADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_EXPULSADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void retiroPendienteAntesDeAceptar() {
        estados(EstadoParticipante.PENDIENTE,EstadoParticipante.ACEPTADO); retiro.retirar(jugador,10L);
        assertThrows(ApiException.class,()->decision.aceptar(organizador,10L,20L));
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_RETIRADO);
    }
    @Test void aceptarAntesDeRetiro() {
        estados(EstadoParticipante.PENDIENTE,EstadoParticipante.ACEPTADO); decision.aceptar(organizador,10L,20L); retiro.retirar(jugador,10L);
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.ACEPTADO,7,TipoEventoPartido.PARTICIPANTE_ACEPTADO,TipoEventoPartido.PARTIDO_COMPLETO,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void retiroAntesDeRechazo() {
        estados(EstadoParticipante.PENDIENTE,EstadoParticipante.ACEPTADO); retiro.retirar(jugador,10L);
        assertThrows(ApiException.class,()->decision.rechazar(organizador,10L,20L));
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_RETIRADO);
    }
    @Test void rechazoAntesDeRetiro() {
        estados(EstadoParticipante.PENDIENTE,EstadoParticipante.ACEPTADO); decision.rechazar(organizador,10L,20L);
        assertThrows(ApiException.class,()->retiro.retirar(jugador,10L));
        finalEstado(EstadoParticipante.RECHAZADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_RECHAZADO);
    }
    @Test void retiradoPuedeReinscribirseDirectamente() {
        partido.setTipoInscripcion(TipoInscripcionPartido.DIRECTA); retiro.retirar(jugador,10L);
        var r = inscripcion.inscribir(jugador,10L,new PartidoInscripcionRequest(PosicionJugador.DEFENSOR));
        assertTrue(r.reinscripcion()); assertEquals(20L,r.participanteId().longValue());
        finalEstado(EstadoParticipante.ACEPTADO,EstadoParticipante.ACEPTADO,7,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO,TipoEventoPartido.PARTICIPANTE_ACEPTADO,TipoEventoPartido.PARTIDO_COMPLETO);
    }
    @Test void expulsadoNoPuedeReinscribirse() {
        partido.setTipoInscripcion(TipoInscripcionPartido.DIRECTA); expulsion.expulsar(organizador,10L,20L);
        assertThrows(ApiException.class,()->inscripcion.inscribir(jugador,10L,new PartidoInscripcionRequest(PosicionJugador.DEFENSOR)));
        finalEstado(EstadoParticipante.EXPULSADO,EstadoParticipante.ACEPTADO,6,TipoEventoPartido.PARTICIPANTE_EXPULSADO,TipoEventoPartido.PARTIDO_REABIERTO);
    }
    @Test void dosSalidasDistintasReabrenUnaSolaVez() {
        retiro.retirar(jugador,10L); expulsion.expulsar(organizador,10L,21L);
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.EXPULSADO,7,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO,TipoEventoPartido.PARTICIPANTE_EXPULSADO);
    }
    @Test void dosSalidasDistintasOrdenInverso() {
        expulsion.expulsar(organizador,10L,21L); retiro.retirar(jugador,10L);
        finalEstado(EstadoParticipante.RETIRADO,EstadoParticipante.EXPULSADO,7,TipoEventoPartido.PARTICIPANTE_EXPULSADO,TipoEventoPartido.PARTIDO_REABIERTO,TipoEventoPartido.PARTICIPANTE_RETIRADO);
    }
    @Test void retiradoPorAprobacionReingresaComoPendiente() {
        retiro.retirar(jugador,10L);
        var r=inscripcion.inscribir(jugador,10L,new PartidoInscripcionRequest(PosicionJugador.DEFENSOR));
        assertTrue(r.reinscripcion()); assertEquals(20L,r.participanteId().longValue());
        finalEstado(EstadoParticipante.PENDIENTE,EstadoParticipante.ACEPTADO,7,TipoEventoPartido.PARTICIPANTE_RETIRADO,TipoEventoPartido.PARTIDO_REABIERTO,TipoEventoPartido.SOLICITUD_ENVIADA);
    }
}
