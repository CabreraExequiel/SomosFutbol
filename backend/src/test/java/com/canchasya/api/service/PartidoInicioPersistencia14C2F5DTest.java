package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "sf.partidos.jpa.test", matches = "true")
class PartidoInicioPersistencia14C2F5DTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"),
            ZoneId.of("America/Argentina/Buenos_Aires"));
    private enum Punto { ANTES_RECHAZO, TRAS_RECHAZO, TRAS_INICIO }
    private static final class FalloControlado extends RuntimeException {
        FalloControlado(Punto punto) { super(punto.name()); }
    }
    private record Caso(Long id, String titulo, List<Long> usuarios) {
        Long organizador() { return usuarios.getFirst(); }
        int pendientes() { return usuarios.size() - 1; }
        User principal() {
            User u = new User();
            u.setId(organizador());
            u.setSuspendido(false);
            return u;
        }
    }
    private record Jugador(Long id, Long usuario, EstadoParticipante estado, PosicionJugador posicion,
                           LocalDateTime creado, LocalDateTime actualizado) {}
    private record Evento(Long id, TipoEventoPartido tipo, Long actor, Long afectado,
                          String detalle, LocalDateTime creado) {}
    private record Foto(String titulo, EstadoPartido estado, Long version, LocalDateTime creado,
                        LocalDateTime actualizado, List<Jugador> jugadores, List<Evento> eventos) {}

    @BeforeAll static void abrir() throws Exception {
        s = new PartidoJpaTestSupport14B1();
        vacias();
    }
    @AfterAll static void cerrar() {
        if (s != null) {
            try { vacias(); } finally { s.close(); }
        }
    }
    private static void vacias() {
        s.transactionTemplate.executeWithoutResult(tx -> {
            assertEquals(0L, s.partidos.count());
            assertEquals(0L, s.participantes.count());
            assertEquals(0L, s.eventos.count());
        });
    }
    private Caso crear() {
        vacias();
        return s.transactionTemplate.execute(tx -> {
            List<?> ids = s.entityManager.createNativeQuery(
                "SELECT id FROM users WHERE suspendido=0 ORDER BY id LIMIT 3").getResultList();
            List<Long> usuarios = ids.stream().map(i -> ((Number)i).longValue()).toList();
            assertTrue(usuarios.size() >= 2, "Se requieren dos usuarios activos de prueba.");
            Long ciudad = ((Number)s.entityManager.createNativeQuery(
                "SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            User actor = s.entityManager.find(User.class, usuarios.getFirst());
            assertTrue(actor.isEnabled());
            PartidoAbierto p = new PartidoAbierto();
            p.setOrganizador(actor);
            p.setCiudad(s.entityManager.getReference(Ciudad.class, ciudad));
            p.setTitulo("TEST14F5D-" + UUID.randomUUID());
            p.setDescripcion("Inicio y reversion");
            p.setUbicacion("Sintetica");
            p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setEstado(EstadoPartido.ABIERTO);
            p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
            p.setFecha(LocalDate.of(2026,12,5));
            p.setHoraInicio(LocalTime.NOON);
            p.setHoraFin(LocalTime.of(13,0));
            p.setCuposTotales(10);
            p.setPrecioPorJugador(new BigDecimal("50.00"));
            p = s.partidos.saveAndFlush(p);
            for (Long uid : usuarios) {
                PartidoParticipante pp = new PartidoParticipante();
                pp.setPartido(p);
                pp.setUsuario(s.entityManager.getReference(User.class, uid));
                pp.setEstado(uid.equals(actor.getId()) ? EstadoParticipante.ACEPTADO : EstadoParticipante.PENDIENTE);
                pp.setPosicionPreferida(PosicionJugador.CUALQUIERA);
                s.participantes.saveAndFlush(pp);
            }
            PartidoEvento e = new PartidoEvento();
            e.setPartido(p);
            e.setActor(actor);
            e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO);
            e.setDetalle("Prueba 14C2F5D");
            s.eventos.saveAndFlush(e);
            return new Caso(p.getId(), p.getTitulo(), usuarios);
        });
    }
    private Foto leer(Caso c) {
        // La lectura comienza fuera de la transaccion del servicio.
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        return s.transactionTemplate.execute(tx -> {
            PartidoAbierto p = s.partidos.findById(c.id()).orElseThrow();
            assertEquals(c.titulo(), p.getTitulo());
            assertEquals(c.organizador(), p.getOrganizador().getId());
            var jugadores = s.entityManager.createQuery(
                "select a from PartidoParticipante a where a.partido.id=:id order by a.id",
                PartidoParticipante.class).setParameter("id", c.id()).getResultList().stream()
                .map(a -> new Jugador(a.getId(), a.getUsuario().getId(), a.getEstado(),
                    a.getPosicionPreferida(), a.getCreatedAt(), a.getUpdatedAt())).toList();
            var eventos = s.entityManager.createQuery(
                "select e from PartidoEvento e where e.partido.id=:id order by e.id",
                PartidoEvento.class).setParameter("id", c.id()).getResultList().stream()
                .map(e -> new Evento(e.getId(), e.getTipoEvento(), e.getActor().getId(),
                    e.getUsuarioAfectado() == null ? null : e.getUsuarioAfectado().getId(),
                    e.getDetalle(), e.getCreatedAt())).toList();
            return new Foto(p.getTitulo(), p.getEstado(), p.getVersion(), p.getCreatedAt(),
                p.getUpdatedAt(), jugadores, eventos);
        });
    }
    private Foto inicial(Caso c) {
        Foto a = leer(c);
        assertEquals(EstadoPartido.ABIERTO, a.estado());
        assertEquals(0L, a.version().longValue());
        assertEquals(c.usuarios(), a.jugadores().stream().map(Jugador::usuario).toList());
        assertEquals(EstadoParticipante.ACEPTADO, a.jugadores().getFirst().estado());
        assertEquals((long)c.pendientes(), a.jugadores().stream()
            .filter(j -> j.estado() == EstadoParticipante.PENDIENTE).count());
        assertEquals(1, a.eventos().size());
        assertEquals(TipoEventoPartido.PARTIDO_CREADO, a.eventos().getFirst().tipo());
        return a;
    }
    private void limpiar(Caso c) {
        s.transactionTemplate.executeWithoutResult(tx -> {
            var p = s.partidos.findByIdForUpdate(c.id()).orElseThrow();
            assertEquals(c.titulo(), p.getTitulo());
            assertEquals(c.organizador(), p.getOrganizador().getId());
            for (String tabla : List.of("partido_eventos", "partido_participantes")) {
                s.entityManager.createNativeQuery("DELETE FROM " + tabla + " WHERE partido_id=:id")
                    .setParameter("id", c.id()).executeUpdate();
            }
            assertEquals(1, s.entityManager.createNativeQuery(
                "DELETE FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid AND titulo=:titulo")
                .setParameter("id", c.id()).setParameter("uid", c.organizador())
                .setParameter("titulo", c.titulo()).executeUpdate());
        });
        vacias();
    }
    private <T> T transaccional(T real, Class<T> tipo) {
        TransactionInterceptor tx = new TransactionInterceptor();
        tx.setTransactionManager(s.transactionManager);
        tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        tx.afterPropertiesSet();
        ProxyFactory proxy = new ProxyFactory(real);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(tx);
        return tipo.cast(proxy.getProxy());
    }
    private UserRepository usuarios() {
        return new JpaRepositoryFactory(s.entityManager).getRepository(UserRepository.class);
    }
    private PartidoInicioService inicio(PartidoEventoRepository eventos) {
        return transaccional(new PartidoInicioService(s.partidos, s.participantes, eventos,
            usuarios(), RELOJ), PartidoInicioService.class);
    }

    @Test void guardaRechazosUnaSolaVezYPermiteFinalizar() {
        Caso c = crear();
        try {
            Foto antes = inicial(c);
            var servicio = inicio(s.eventos);
            var r = servicio.iniciar(c.principal(), c.id(), new PartidoIniciarRequest(0L, true));
            assertEquals(1L, r.version().longValue());
            assertEquals(1L, r.partido().jugadoresAceptados());
            assertEquals(9L, r.partido().cuposDisponibles());
            Foto enCurso = leer(c);
            assertEquals(EstadoPartido.EN_CURSO, enCurso.estado());
            assertEquals(1L, enCurso.version().longValue());
            assertEquals(antes.jugadores().getFirst(), enCurso.jugadores().getFirst());
            assertEquals(c.usuarios().size(), enCurso.jugadores().size());
            assertEquals(c.pendientes() + 2, enCurso.eventos().size());
            assertEquals(antes.eventos().getFirst(), enCurso.eventos().getFirst());
            for (int i = 1; i <= c.pendientes(); i++) {
                var j = enCurso.jugadores().get(i);
                var e = enCurso.eventos().get(i);
                assertEquals(antes.jugadores().get(i).id(), j.id());
                assertEquals(c.usuarios().get(i), j.usuario());
                assertEquals(PosicionJugador.CUALQUIERA, j.posicion());
                assertEquals(EstadoParticipante.RECHAZADO, j.estado());
                assertEquals(TipoEventoPartido.PARTICIPANTE_RECHAZADO, e.tipo());
                assertEquals(c.organizador(), e.actor());
                assertEquals(j.usuario(), e.afectado());
                assertEquals("Solicitud rechazada automaticamente al iniciar el partido", e.detalle());
            }
            Evento iniciado = enCurso.eventos().getLast();
            assertEquals(TipoEventoPartido.PARTIDO_INICIADO, iniciado.tipo());
            assertEquals(c.organizador(), iniciado.actor());
            assertNull(iniciado.afectado());
            var error = assertThrows(ApiException.class, () ->
                servicio.iniciar(c.principal(), c.id(), new PartidoIniciarRequest(1L, true)));
            assertEquals(HttpStatus.CONFLICT, error.getStatus());
            assertEquals(enCurso, leer(c));
            var fin = transaccional(new PartidoFinalizacionService(s.partidos, s.participantes,
                s.eventos, usuarios(), RELOJ), PartidoFinalizacionService.class);
            fin.finalizar(c.principal(), c.id(), new PartidoFinalizarRequest(1L, true));
            Foto ultima = leer(c);
            assertEquals(EstadoPartido.FINALIZADO, ultima.estado());
            assertEquals(2L, ultima.version().longValue());
            assertEquals(enCurso.jugadores(), ultima.jugadores());
            assertEquals(enCurso.eventos().size() + 1, ultima.eventos().size());
            assertEquals(enCurso.eventos(), ultima.eventos().subList(0, enCurso.eventos().size()));
            assertEquals(TipoEventoPartido.PARTIDO_FINALIZADO, ultima.eventos().getLast().tipo());
            System.out.println("14C2F5D_COMMIT_OK pendientes=" + c.pendientes());
        } finally { limpiar(c); }
    }

    private PartidoEventoRepository interrumpir(Caso c, Punto punto) {
        ProxyFactory filtro = new ProxyFactory();
        filtro.setInterfaces(PartidoEventoRepository.class);
        filtro.setTarget(s.eventos);
        filtro.addAdvice((MethodInterceptor) llamada -> {
            if (!llamada.getMethod().getName().equals("saveAndFlush")) return llamada.proceed();
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            var e = (PartidoEvento) llamada.getArguments()[0];
            boolean rechazo = e.getTipoEvento() == TipoEventoPartido.PARTICIPANTE_RECHAZADO;
            if (rechazo && punto != Punto.TRAS_INICIO) {
                assertEquals(1L, s.participantes.countByPartido_IdAndEstado(c.id(), EstadoParticipante.RECHAZADO));
                assertEquals(1L, s.eventos.countByPartido_Id(c.id()));
                if (punto == Punto.ANTES_RECHAZO) throw new FalloControlado(punto);
            }
            Object guardado = llamada.proceed();
            if (rechazo && punto == Punto.TRAS_RECHAZO) {
                assertEquals(2L, s.eventos.countByPartido_Id(c.id()));
                throw new FalloControlado(punto);
            }
            if (e.getTipoEvento() == TipoEventoPartido.PARTIDO_INICIADO && punto == Punto.TRAS_INICIO) {
                assertEquals(c.pendientes() + 2L, s.eventos.countByPartido_Id(c.id()));
                assertEquals(0L, s.participantes.countByPartido_IdAndEstado(c.id(), EstadoParticipante.PENDIENTE));
                Object[] fila = (Object[])s.entityManager.createNativeQuery(
                    "SELECT estado, version FROM partidos_abiertos WHERE id=:id")
                    .setParameter("id", c.id()).getSingleResult();
                assertEquals("EN_CURSO", fila[0]);
                assertEquals(1L, ((Number)fila[1]).longValue());
                throw new FalloControlado(punto);
            }
            return guardado;
        });
        return (PartidoEventoRepository)filtro.getProxy();
    }
    private void revertir(Punto punto) {
        Caso c = crear();
        try {
            Foto antes = inicial(c);
            var servicio = inicio(interrumpir(c, punto));
            var fallo = assertThrows(FalloControlado.class, () ->
                servicio.iniciar(c.principal(), c.id(), new PartidoIniciarRequest(0L, true)));
            assertEquals(punto.name(), fallo.getMessage());
            assertEquals(antes, leer(c));
            System.out.println("14C2F5D_ROLLBACK_" + punto + "_OK");
        } finally { limpiar(c); }
    }
    @Test void revierteAntesDelPrimerEventoDeRechazo() { revertir(Punto.ANTES_RECHAZO); }
    @Test void revierteTrasElPrimerEventoDeRechazo() { revertir(Punto.TRAS_RECHAZO); }
    @Test void revierteTrasGuardarElEventoDeInicio() { revertir(Punto.TRAS_INICIO); }
}
