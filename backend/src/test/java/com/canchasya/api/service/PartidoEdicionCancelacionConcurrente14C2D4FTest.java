package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.*;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;
import com.canchasya.api.exception.ApiException;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoEdicionCancelacionConcurrente14C2D4FTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private record Fixture(Long id, Long usuario, Long ciudad, String titulo) {}
    private record Estado(String titulo, Long version, EstadoPartido estado, LocalDateTime creado, LocalDateTime actualizado, long participantes, long eventos) {}
    private static final class FalloControlado extends RuntimeException {}

    @BeforeAll static void iniciar() throws Exception {
        s = new PartidoJpaTestSupport14B1();
        vacias();
    }
    @AfterAll static void cerrar() {
        if (s != null) { try { vacias(); } finally { s.close(); } }
    }
    private static void vacias() {
        s.transactionTemplate.executeWithoutResult(t -> {
            assertEquals(0L, s.partidos.count());
            assertEquals(0L, s.participantes.count());
            assertEquals(0L, s.eventos.count());
        });
    }
    private Fixture crear() {
        return s.transactionTemplate.execute(t -> {
            Long uid = ((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM users WHERE suspendido=0").getSingleResult()).longValue();
            Long cid = ((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            User u = s.entityManager.find(User.class, uid);
            assertTrue(u.isEnabled());
            PartidoAbierto p = new PartidoAbierto();
            p.setOrganizador(u);
            p.setCiudad(s.entityManager.getReference(Ciudad.class, cid));
            p.setTitulo("TEST14D4F-" + UUID.randomUUID());
            p.setDescripcion("Fixture rollback");
            p.setUbicacion("Ubicacion sintetica");
            p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setEstado(EstadoPartido.ABIERTO);
            p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
            p.setFecha(LocalDate.of(2026,12,10));
            p.setHoraInicio(LocalTime.of(20,0));
            p.setHoraFin(LocalTime.of(21,0));
            p.setCuposTotales(10);
            p.setPrecioPorJugador(new BigDecimal("50.00"));
            p = s.partidos.saveAndFlush(p);
            PartidoParticipante pp = new PartidoParticipante();
            pp.setPartido(p); pp.setUsuario(u);
            pp.setEstado(EstadoParticipante.ACEPTADO);
            pp.setPosicionPreferida(PosicionJugador.CUALQUIERA);
            s.participantes.saveAndFlush(pp);
            PartidoEvento e = new PartidoEvento();
            e.setPartido(p); e.setActor(u); e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO);
            e.setDetalle("Fixture rollback");
            s.eventos.saveAndFlush(e);
            return new Fixture(p.getId(),uid,cid,p.getTitulo());
        });
    }
    private Estado leer(Fixture f) {
        return s.transactionTemplate.execute(t -> {
            PartidoAbierto p = s.partidos.findById(f.id()).orElseThrow();
            return new Estado(p.getTitulo(),p.getVersion(),p.getEstado(),p.getCreatedAt(),p.getUpdatedAt(),
                s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO),s.eventos.countByPartido_Id(f.id()));
        });
    }
    private void limpiar(Fixture f) {
        s.transactionTemplate.executeWithoutResult(t -> {
            Object titulo = s.entityManager.createNativeQuery("SELECT titulo FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid")
                .setParameter("id",f.id()).setParameter("uid",f.usuario()).getSingleResult();
            assertTrue(titulo.equals(f.titulo()) || titulo.equals(f.titulo()+" A") || titulo.equals(f.titulo()+" B"));
            for(String tabla : new String[]{"partido_eventos","partido_participantes"}) {
                s.entityManager.createNativeQuery("DELETE FROM "+tabla+" WHERE partido_id=:id").setParameter("id",f.id()).executeUpdate();
            }
            assertEquals(1,s.entityManager.createNativeQuery("DELETE FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid")
                .setParameter("id",f.id()).setParameter("uid",f.usuario()).executeUpdate());
        });
        vacias();
    }
    private PartidoCancelacionService servicio(PartidoAbiertoRepository partidos, PartidoEventoRepository eventos) {
        JpaRepositoryFactory factory = new JpaRepositoryFactory(s.entityManager);
        PartidoCancelacionService real = new PartidoCancelacionService(partidos,s.participantes,eventos,
            factory.getRepository(UserRepository.class),CLOCK);
        TransactionInterceptor tx = new TransactionInterceptor();
        tx.setTransactionManager(s.transactionManager);
        tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        tx.afterPropertiesSet();
        ProxyFactory proxy = new ProxyFactory(real);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(tx);
        return (PartidoCancelacionService)proxy.getProxy();
    }
    private PartidoCancelarRequest solicitud(Fixture f, String sufijo) {
        return new PartidoCancelarRequest(0L,true,"Cancelacion concurrente"+sufijo);
    }
    private PartidoEdicionService servicioEdicion(PartidoAbiertoRepository partidos, PartidoEventoRepository eventos) {
        JpaRepositoryFactory factory = new JpaRepositoryFactory(s.entityManager);
        PartidoEdicionService real = new PartidoEdicionService(partidos,s.participantes,eventos,
            factory.getRepository(UserRepository.class),factory.getRepository(CiudadRepository.class),CLOCK);
        TransactionInterceptor tx = new TransactionInterceptor();
        tx.setTransactionManager(s.transactionManager);
        tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        tx.afterPropertiesSet();
        ProxyFactory proxy = new ProxyFactory(real);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(tx);
        return (PartidoEdicionService)proxy.getProxy();
    }
    private PartidoEditarRequest solicitudEdicion(Fixture f, String sufijo) {
        return new PartidoEditarRequest(0L,f.titulo()+sufijo,"Fixture rollback",ModalidadPartido.FUTBOL_5,
            f.ciudad(),"Ubicacion sintetica",LocalDate.of(2026,12,10),LocalTime.of(20,0),LocalTime.of(21,0),10,new BigDecimal("50.00"),TipoInscripcionPartido.APROBACION);
    }
    private User principal(Fixture f) {
        User u = new User(); u.setId(f.usuario()); u.setSuspendido(false); return u;
    }
    private void esperar(CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(10, TimeUnit.SECONDS), "Latch agotado");
    }
    private void ejecutar(boolean edicionPrimera, boolean rollback) throws Exception {
        Fixture f = crear();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch primeraGuardada = new CountDownLatch(1);
        CountDownLatch segundaIntentaBloqueo = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        try {
            Estado antes = leer(f);
            assertEquals(0L, antes.version().longValue());
            assertEquals(EstadoPartido.ABIERTO,antes.estado());
            assertEquals(1L, antes.eventos());
            assertEquals(1L, antes.participantes());
            PartidoEventoRepository auditoriaA = mock(PartidoEventoRepository.class);
            when(auditoriaA.saveAndFlush(any(PartidoEvento.class))).thenAnswer(inv -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                PartidoEvento e = s.eventos.saveAndFlush(inv.getArgument(0,PartidoEvento.class));
                assertNotNull(e.getId());
                assertEquals(edicionPrimera ? TipoEventoPartido.PARTIDO_EDITADO : TipoEventoPartido.PARTIDO_CANCELADO,e.getTipoEvento());
                Object[] fila = (Object[])s.entityManager.createNativeQuery("SELECT estado,version FROM partidos_abiertos WHERE id=:id").setParameter("id",f.id()).getSingleResult();
                assertEquals(edicionPrimera ? "ABIERTO" : "CANCELADO",fila[0]);
                assertEquals(1L,((Number)fila[1]).longValue());
                assertEquals(2L,s.eventos.countByPartido_Id(f.id()));
                primeraGuardada.countDown();
                esperar(liberar);
                if (rollback) throw new FalloControlado();
                return e;
            });
            PartidoAbiertoRepository partidosB = mock(PartidoAbiertoRepository.class,
                org.mockito.AdditionalAnswers.delegatesTo(s.partidos));
            doAnswer(inv -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                s.entityManager.createNativeQuery("SET SESSION innodb_lock_wait_timeout = 5").executeUpdate();
                segundaIntentaBloqueo.countDown();
                return s.partidos.findByIdForUpdate(inv.getArgument(0,Long.class));
            }).when(partidosB).findByIdForUpdate(f.id());
            PartidoCancelacionService cancelA = servicio(s.partidos,auditoriaA);
            PartidoCancelacionService cancelB = servicio(partidosB,s.eventos);
            PartidoEdicionService editA = servicioEdicion(s.partidos,auditoriaA);
            PartidoEdicionService editB = servicioEdicion(partidosB,s.eventos);
            Future<String> fa = pool.submit(() -> {
                try {
                    assertEquals(1L,(edicionPrimera ? editA.editar(principal(f),f.id(),solicitudEdicion(f," A")) : cancelA.cancelar(principal(f),f.id(),solicitud(f," A"))).version().longValue());
                    return "COMMIT";
                } catch (FalloControlado e) { return "ROLLBACK"; }
            });
            esperar(primeraGuardada);
            Future<String> fb = pool.submit(() -> {
                try {
                    assertEquals(1L,(edicionPrimera ? cancelB.cancelar(principal(f),f.id(),solicitud(f," B")) : editB.editar(principal(f),f.id(),solicitudEdicion(f," B"))).version().longValue());
                    return "COMMIT";
                } catch (ApiException e) {
                    assertEquals(HttpStatus.CONFLICT,e.getStatus());
                    return "CONFLICTO";
                }
            });
            esperar(segundaIntentaBloqueo);
            assertThrows(TimeoutException.class, () -> fb.get(500,TimeUnit.MILLISECONDS));
            liberar.countDown();
            assertEquals(rollback ? "ROLLBACK" : "COMMIT",fa.get(15,TimeUnit.SECONDS));
            assertEquals(rollback ? "COMMIT" : "CONFLICTO",fb.get(15,TimeUnit.SECONDS));
            Estado despues = leer(f);
            boolean ganaEdicion = edicionPrimera != rollback;
            assertEquals(ganaEdicion ? f.titulo()+(rollback ? " B" : " A") : f.titulo(),despues.titulo());
            assertEquals(1L,despues.version().longValue());
            assertEquals(2L,despues.eventos());
            assertEquals(antes.participantes(),despues.participantes());
            assertEquals(antes.creado(),despues.creado());
            assertEquals(ganaEdicion ? EstadoPartido.ABIERTO : EstadoPartido.CANCELADO,despues.estado());
            s.transactionTemplate.executeWithoutResult(t -> {
                var pagina = s.eventos.findByPartido_IdAndTipoEventoOrderByCreatedAtDescIdDesc(f.id(),ganaEdicion ? TipoEventoPartido.PARTIDO_EDITADO : TipoEventoPartido.PARTIDO_CANCELADO,org.springframework.data.domain.PageRequest.of(0,10));
                assertEquals(1L,pagina.getTotalElements());
                PartidoEvento evento = pagina.getContent().get(0);
                assertEquals(f.usuario(),evento.getActor().getId());
                assertEquals(ganaEdicion ? "Datos del partido actualizados" : "Partido cancelado por el organizador. Motivo: Cancelacion concurrente"+(rollback ? " B" : " A"),evento.getDetalle());
                assertEquals(0L,s.eventos.findByPartido_IdAndTipoEventoOrderByCreatedAtDescIdDesc(f.id(),ganaEdicion ? TipoEventoPartido.PARTIDO_CANCELADO : TipoEventoPartido.PARTIDO_EDITADO,org.springframework.data.domain.PageRequest.of(0,10)).getTotalElements());
                assertEquals(1L,s.participantes.count());
            });
            System.out.println("14C2D4F_"+(edicionPrimera ? "EDICION" : "CANCELACION")+"_"+(rollback ? "ROLLBACK" : "COMMIT")+"_OK");
        } finally {
            liberar.countDown();
            pool.shutdown();
            if (!pool.awaitTermination(30,TimeUnit.SECONDS)) {
                pool.shutdownNow();
                if (!pool.awaitTermination(15,TimeUnit.SECONDS)) throw new IllegalStateException("Hilos activos; fixture conservado para revision");
            }
            limpiar(f);
        }
    }
    @Test void edicionConfirmaCancelacionRechazada() throws Exception { ejecutar(true,false); }
    @Test void edicionRevierteCancelacionConfirma() throws Exception { ejecutar(true,true); }
    @Test void cancelacionConfirmaEdicionRechazada() throws Exception { ejecutar(false,false); }
    @Test void cancelacionRevierteEdicionConfirma() throws Exception { ejecutar(false,true); }
}