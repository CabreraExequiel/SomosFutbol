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
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "sf.partidos.jpa.test", matches = "true")
class PartidoFinalizacionConcurrente14C2F5FTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"),
            ZoneId.of("America/Argentina/Buenos_Aires"));
    private enum Punto { DOBLE_FIN, INICIO_Y_FIN }
    private static final class FalloControlado extends RuntimeException {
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
            assertTrue(usuarios.size() == 3, "Se requieren tres usuarios activos de prueba.");
            Long ciudad = ((Number)s.entityManager.createNativeQuery(
                "SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            User actor = s.entityManager.find(User.class, usuarios.getFirst());
            assertTrue(actor.isEnabled());
            PartidoAbierto p = new PartidoAbierto();
            p.setOrganizador(actor);
            p.setCiudad(s.entityManager.getReference(Ciudad.class, ciudad));
            p.setTitulo("TEST14F5F-" + UUID.randomUUID());
            p.setDescripcion("Finalizacion concurrente");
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
            e.setDetalle("Prueba 14C2F5F");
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
    private PartidoInicioService servicio(PartidoAbiertoRepository partidos, PartidoEventoRepository eventos) {
        return transaccional(new PartidoInicioService(partidos, s.participantes, eventos,
            usuarios(), RELOJ), PartidoInicioService.class);
    }
    private PartidoFinalizacionService cierre(PartidoAbiertoRepository partidos, PartidoEventoRepository eventos) {
        return transaccional(new PartidoFinalizacionService(partidos, s.participantes, eventos,
            usuarios(), RELOJ), PartidoFinalizacionService.class);
    }
    private static <T> T observar(Class<T> tipo, T delegado, MethodInterceptor interceptor) {
        ProxyFactory p = new ProxyFactory();
        p.setInterfaces(tipo);
        p.setTarget(delegado);
        p.addAdvice(interceptor);
        return tipo.cast(p.getProxy());
    }
    private long conexionActual() {
        assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
        assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),
                     TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
        return ((Number)s.entityManager.createNativeQuery("SELECT CONNECTION_ID()")
                .getSingleResult()).longValue();
    }
    private enum Resultado { CONFIRMADO, REVERTIDO, CONFLICTO }
    private Resultado iniciar(Caso c, PartidoInicioService servicio) {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        try {
            var r = servicio.iniciar(c.principal(), c.id(), new PartidoIniciarRequest(0L, true));
            assertEquals(1L, r.version().longValue());
            assertEquals(EstadoPartido.EN_CURSO, r.partido().estado());
            assertEquals(1L, r.partido().jugadoresAceptados());
            assertEquals(9L, r.partido().cuposDisponibles());
            return Resultado.CONFIRMADO;
        } catch (FalloControlado controlado) {
            return Resultado.REVERTIDO;
        } catch (ApiException e) {
            assertEquals(HttpStatus.CONFLICT, e.getStatus());
            return Resultado.CONFLICTO;
        } finally {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }
    }
    private Resultado finalizar(Caso c, PartidoFinalizacionService servicio, long version) {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        try {
            var r = servicio.finalizar(c.principal(), c.id(), new PartidoFinalizarRequest(version, true));
            assertEquals(2L, r.version().longValue());
            assertEquals(EstadoPartido.FINALIZADO, r.partido().estado());
            assertEquals(1L, r.partido().jugadoresAceptados());
            assertEquals(9L, r.partido().cuposDisponibles());
            assertFalse(r.puedeEditar());
            assertFalse(r.puedeCancelar());
            return Resultado.CONFIRMADO;
        } catch (FalloControlado controlado) {
            return Resultado.REVERTIDO;
        } catch (ApiException e) {
            assertEquals(HttpStatus.CONFLICT, e.getStatus());
            return Resultado.CONFLICTO;
        } finally {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }
    }

    private static void esperar(CountDownLatch senal, Future<Resultado> tarea, String punto) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!senal.await(50, TimeUnit.MILLISECONDS)) {
            if (tarea.isDone()) throw new AssertionError(punto + " termino antes de tiempo: " + tarea.get());
            if (System.nanoTime() >= limite) throw new AssertionError("Tiempo agotado en " + punto);
        }
    }
    // La misma cuenta temporal observa solo su propia consulta B, sin privilegios globales.
    private void verificarEspera(long idB, Future<Resultado> tarea) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        long observada = 0;
        try (var con = s.dataSource.getConnection();
             var consulta = con.prepareStatement(
                 "SELECT INFO FROM information_schema.PROCESSLIST WHERE ID=? AND DB=DATABASE()")) {
            consulta.setLong(1, idB);
            while (System.nanoTime() < limite) {
                if (tarea.isDone()) throw new AssertionError("B no espero el bloqueo: " + tarea.get());
                try (var filas = consulta.executeQuery()) {
                    String sql = filas.next() ? filas.getString(1) : null;
                    String texto = sql == null ? "" : sql.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
                    if (texto.contains("PARTIDOS_ABIERTOS") && texto.contains("FOR UPDATE")) {
                        long ahora = System.nanoTime();
                        if (observada == 0) observada = ahora;
                        if (ahora - observada >= TimeUnit.MILLISECONDS.toNanos(120)) return;
                    } else {
                        observada = 0;
                    }
                }
                Thread.sleep(30);
            }
        }
        throw new AssertionError("No se pudo observar el SELECT FOR UPDATE de B mientras A estaba en pausa.");
    }

    private void comprobarResultado(Caso c, Foto antes) {
        Foto fin = leer(c);
        assertEquals(EstadoPartido.EN_CURSO, fin.estado());
        assertEquals(1L, fin.version().longValue());
        assertEquals(antes.creado(), fin.creado());
        assertEquals(antes.jugadores().getFirst(), fin.jugadores().getFirst());
        assertEquals(c.usuarios().size(), fin.jugadores().size());
        assertEquals(c.pendientes() + 2, fin.eventos().size());
        assertEquals(antes.eventos().getFirst(), fin.eventos().getFirst());
        for (int i = 1; i <= c.pendientes(); i++) {
            var j = fin.jugadores().get(i);
            var e = fin.eventos().get(i);
            assertEquals(antes.jugadores().get(i).id(), j.id());
            assertEquals(antes.jugadores().get(i).creado(), j.creado());
            assertEquals(c.usuarios().get(i), j.usuario());
            assertEquals(PosicionJugador.CUALQUIERA, j.posicion());
            assertEquals(EstadoParticipante.RECHAZADO, j.estado());
            assertEquals(TipoEventoPartido.PARTICIPANTE_RECHAZADO, e.tipo());
            assertEquals(c.organizador(), e.actor());
            assertEquals(j.usuario(), e.afectado());
            assertEquals("Solicitud rechazada automaticamente al iniciar el partido", e.detalle());
        }
        var inicio = fin.eventos().getLast();
        assertEquals(TipoEventoPartido.PARTIDO_INICIADO, inicio.tipo());
        assertEquals(c.organizador(), inicio.actor());
        assertNull(inicio.afectado());
    }

    private void comprobarCierre(Caso c, Foto enCurso) {
        Foto fin = leer(c);
        assertEquals(EstadoPartido.FINALIZADO, fin.estado());
        assertEquals(2L, fin.version().longValue());
        assertEquals(enCurso.creado(), fin.creado());
        assertEquals(enCurso.jugadores(), fin.jugadores());
        assertEquals(5, fin.eventos().size());
        assertEquals(enCurso.eventos(), fin.eventos().subList(0, 4));
        var cierre = fin.eventos().getLast();
        assertEquals(TipoEventoPartido.PARTIDO_FINALIZADO, cierre.tipo());
        assertEquals(c.organizador(), cierre.actor());
        assertNull(cierre.afectado());
        assertEquals("Partido finalizado por el organizador", cierre.detalle());
        assertEquals(Resultado.CONFLICTO, finalizar(c, cierre(s.partidos, s.eventos), 2L));
        assertEquals(fin, leer(c));
    }

    private void competir(Punto punto, boolean revertir) throws Exception {
        Caso c = crear();
        var pausaA = new CountDownLatch(1);
        var intentoB = new CountDownLatch(1);
        var liberar = new CountDownLatch(1);
        var conexionA = new AtomicLong();
        var conexionB = new AtomicLong();
        var bloqueoObtenido = new AtomicBoolean();
        var pool = Executors.newFixedThreadPool(2);
        try {
            Foto original = inicial(c);
            boolean doble = punto == Punto.DOBLE_FIN;
            if (doble) {
                assertEquals(Resultado.CONFIRMADO, iniciar(c, servicio(s.partidos, s.eventos)));
                comprobarResultado(c, original);
            }
            Foto antes = doble ? leer(c) : original;
            assertEquals(2, c.pendientes());
            var auditoriaA = observar(PartidoEventoRepository.class, s.eventos, llamada -> {
                Object guardado = llamada.proceed();
                if (!llamada.getMethod().getName().equals("saveAndFlush")) return guardado;
                var evento = (PartidoEvento)guardado;
                boolean inicio = punto == Punto.INICIO_Y_FIN;
                var buscado = inicio ? TipoEventoPartido.PARTIDO_INICIADO
                                     : TipoEventoPartido.PARTIDO_FINALIZADO;
                if (evento.getTipoEvento() == buscado && pausaA.getCount() != 0) {
                    assertNotNull(evento.getId());
                    conexionA.set(conexionActual());
                    assertEquals(inicio ? 4L : 5L, s.eventos.countByPartido_Id(c.id()));
                    assertEquals(2L,
                        s.participantes.countByPartido_IdAndEstado(c.id(), EstadoParticipante.RECHAZADO));
                    pausaA.countDown();
                    if (!liberar.await(35, TimeUnit.SECONDS)) throw new AssertionError("No se libero A");
                    if (revertir) throw new FalloControlado();
                }
                return guardado;
            });
            var partidosB = observar(PartidoAbiertoRepository.class, s.partidos, llamada -> {
                if (!llamada.getMethod().getName().equals("findByIdForUpdate")) return llamada.proceed();
                assertEquals(c.id(), llamada.getArguments()[0]);
                conexionB.set(conexionActual());
                s.entityManager.createNativeQuery("SET SESSION innodb_lock_wait_timeout = 20").executeUpdate();
                intentoB.countDown();
                Object respuesta = llamada.proceed();
                bloqueoObtenido.set(true);
                var p = (PartidoAbierto)((Optional<?>)respuesta).orElseThrow();
                long versionEsperada = antes.version() + (revertir ? 0L : 1L);
                EstadoPartido estadoEsperado = revertir ? antes.estado()
                    : (doble ? EstadoPartido.FINALIZADO : EstadoPartido.EN_CURSO);
                assertEquals(estadoEsperado, p.getEstado());
                assertEquals(versionEsperada, p.getVersion().longValue());
                assertEquals(estadoEsperado == EstadoPartido.ABIERTO ? 2L : 0L,
                    s.participantes.countByPartido_IdAndEstado(c.id(), EstadoParticipante.PENDIENTE));
                assertEquals(revertir ? (long)antes.eventos().size() : (doble ? 5L : 4L),
                    s.eventos.countByPartido_Id(c.id()));
                return respuesta;
            });
            var b = cierre(partidosB, s.eventos);
            Future<Resultado> fa;
            if (doble) {
                var a = cierre(s.partidos, auditoriaA);
                fa = pool.submit(() -> finalizar(c, a, antes.version()));
            } else {
                var a = servicio(s.partidos, auditoriaA);
                fa = pool.submit(() -> iniciar(c, a));
            }
            esperar(pausaA, fa, "A");
            Future<Resultado> fb = pool.submit(() -> finalizar(c, b, antes.version()));
            esperar(intentoB, fb, "B");
            assertTrue(conexionA.get() > 0 && conexionB.get() > 0 && conexionA.get() != conexionB.get());
            verificarEspera(conexionB.get(), fb);
            // Una tercera transaccion solo debe ver la version confirmada.
            assertEquals(antes, leer(c));
            assertFalse(bloqueoObtenido.get());
            assertFalse(fa.isDone());
            assertFalse(fb.isDone());
            liberar.countDown();
            Resultado ra = fa.get(25, TimeUnit.SECONDS);
            Resultado rb = fb.get(25, TimeUnit.SECONDS);
            assertTrue(bloqueoObtenido.get());
            assertEquals(revertir ? Resultado.REVERTIDO : Resultado.CONFIRMADO, ra);
            assertEquals(doble && revertir ? Resultado.CONFIRMADO : Resultado.CONFLICTO, rb);
            if (doble) {
                comprobarCierre(c, antes);
            } else if (revertir) {
                assertEquals(original, leer(c));
            } else {
                // El cierre con version 0 debe fallar. Al actualizar a version 1 se puede cerrar.
                comprobarResultado(c, original);
                Foto vigente = leer(c);
                assertEquals(Resultado.CONFIRMADO, finalizar(c, cierre(s.partidos, s.eventos), vigente.version()));
                comprobarCierre(c, vigente);
            }
            System.out.println("14C2F5F_" + punto + "_A_" + ra + "_B_" + rb + "_OK");
        } finally {
            liberar.countDown();
            pool.shutdown();
            if (!pool.awaitTermination(30, TimeUnit.SECONDS)) {
                pool.shutdownNow();
                if (!pool.awaitTermination(15, TimeUnit.SECONDS))
                    throw new IllegalStateException("Hay tareas activas. Se conserva el caso para revision.");
            }
            limpiar(c);
        }
    }

    @Test void dobleCierrePrimeroConfirma() throws Exception { competir(Punto.DOBLE_FIN, false); }
    @Test void dobleCierrePrimeroRevierte() throws Exception { competir(Punto.DOBLE_FIN, true); }
    @Test void inicioConfirmaCierreConVersionAntigua() throws Exception { competir(Punto.INICIO_Y_FIN, false); }
    @Test void inicioRevierteCierreSobreAbierto() throws Exception { competir(Punto.INICIO_Y_FIN, true); }
}
