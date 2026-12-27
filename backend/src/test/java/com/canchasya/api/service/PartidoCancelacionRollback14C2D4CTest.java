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
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoCancelacionRollback14C2D4CTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private record Fixture(Long id, Long usuario, Long ciudad, String titulo) {}
    private record Estado(String titulo, Long version, EstadoPartido estado, LocalDateTime creado, LocalDateTime actualizado, long participantes, long eventos, long totalParticipantes) {}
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
            p.setTitulo("TEST14D4C-" + UUID.randomUUID());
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
                s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO),s.eventos.countByPartido_Id(f.id()),s.participantes.count());
        });
    }
    private void limpiar(Fixture f) {
        s.transactionTemplate.executeWithoutResult(t -> {
            Object titulo = s.entityManager.createNativeQuery("SELECT titulo FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid")
                .setParameter("id",f.id()).setParameter("uid",f.usuario()).getSingleResult();
            assertEquals(f.titulo(),titulo);
            for(String tabla : new String[]{"partido_eventos","partido_participantes"}) {
                s.entityManager.createNativeQuery("DELETE FROM "+tabla+" WHERE partido_id=:id").setParameter("id",f.id()).executeUpdate();
            }
            assertEquals(1,s.entityManager.createNativeQuery("DELETE FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid")
                .setParameter("id",f.id()).setParameter("uid",f.usuario()).executeUpdate());
        });
        vacias();
    }
    private PartidoCancelacionService servicio(PartidoEventoRepository eventos) {
        JpaRepositoryFactory factory = new JpaRepositoryFactory(s.entityManager);
        PartidoCancelacionService real = new PartidoCancelacionService(s.partidos,s.participantes,eventos,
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
    private void ejecutar(int modo) {
        Fixture f = crear();
        try {
            Estado antes = leer(f);
            assertEquals(0L,antes.version().longValue());
            assertEquals(EstadoPartido.ABIERTO,antes.estado());
            assertEquals(1L,antes.participantes());
            assertEquals(1L,antes.eventos());
            User principal = new User();
            principal.setId(f.usuario());
            principal.setSuspendido(false);
            PartidoCancelarRequest req = new PartidoCancelarRequest(0L,true,"Fallo controlado 14C2D4C");
            PartidoEventoRepository auditoria = mock(PartidoEventoRepository.class);
            when(auditoria.saveAndFlush(any(PartidoEvento.class))).thenAnswer(inv -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                Object[] fila = (Object[])s.entityManager.createNativeQuery("SELECT estado,version FROM partidos_abiertos WHERE id=:id").setParameter("id",f.id()).getSingleResult();
                assertEquals("CANCELADO",fila[0]);
                assertEquals(1L,((Number)fila[1]).longValue());
                assertEquals(1L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
                assertEquals(1L,s.eventos.countByPartido_Id(f.id()));
                if(modo==1) throw new FalloControlado();
                PartidoEvento e = s.eventos.saveAndFlush(inv.getArgument(0,PartidoEvento.class));
                assertNotNull(e.getId());
                assertEquals(TipoEventoPartido.PARTIDO_CANCELADO,e.getTipoEvento());
                assertEquals("Partido cancelado por el organizador. Motivo: Fallo controlado 14C2D4C",e.getDetalle());
                assertEquals(2L,s.eventos.countByPartido_Id(f.id()));
                if(modo==2) throw new FalloControlado();
                return e;
            });
            PartidoCancelacionService servicio = servicio(auditoria);
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            if(modo==0) {
                PartidoAdministracionResponse r = servicio.cancelar(principal,f.id(),req);
                assertEquals(1L,r.version().longValue());
                assertFalse(r.puedeEditar());
                assertFalse(r.puedeCancelar());
            } else {
                assertThrows(FalloControlado.class,()->servicio.cancelar(principal,f.id(),req));
            }
            verify(auditoria,times(1)).saveAndFlush(any(PartidoEvento.class));
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            Estado despues = leer(f);
            if(modo==0) {
                assertEquals(antes.titulo(),despues.titulo());
                assertEquals(1L,despues.version().longValue());
                assertEquals(2L,despues.eventos());
                assertEquals(antes.creado(),despues.creado());
                assertEquals(antes.participantes(),despues.participantes());
                assertEquals(antes.totalParticipantes(),despues.totalParticipantes());
                assertEquals(EstadoPartido.CANCELADO,despues.estado());
            } else assertEquals(antes,despues);
            System.out.println("14C2D4C_ROLLBACK_MODO_"+modo+"_OK");
        } finally { limpiar(f); }
    }
    @Test void controlPositivoCommit() { ejecutar(0); }
    @Test void rollbackAntesDeEvento() { ejecutar(1); }
    @Test void rollbackDespuesDeEvento() { ejecutar(2); }
}