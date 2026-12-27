package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import java.time.*;
import java.util.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.concurrent.atomic.AtomicInteger;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoParticipanteSalidaRollback14C2E5GTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"),ZoneId.of("America/Argentina/Buenos_Aires"));
    private record Fixture(Long id, Long org, Long a, Long b, Long pa, Long pb, Long po, String titulo, int cupos) {}
    @BeforeAll static void iniciar() throws Exception { s=new PartidoJpaTestSupport14B1(); vacias(); }
    @AfterAll static void cerrar() { if(s!=null) { try { vacias(); } finally { s.close(); } } }
    private static void vacias() {
        s.transactionTemplate.executeWithoutResult(t->{assertEquals(0L,s.partidos.count());assertEquals(0L,s.participantes.count());assertEquals(0L,s.eventos.count());});
    }
    private Long participante(PartidoAbierto p,Long u,EstadoParticipante estado) {
        PartidoParticipante pp=new PartidoParticipante();pp.setPartido(p);pp.setUsuario(s.entityManager.getReference(User.class,u));pp.setEstado(estado);pp.setPosicionPreferida(PosicionJugador.CUALQUIERA);
        return s.participantes.saveAndFlush(pp).getId();
    }
    private Fixture crear(boolean pendiente,boolean abierta) {
        vacias();
        return s.transactionTemplate.execute(t->{
            List<?> ids=s.entityManager.createNativeQuery("SELECT id FROM users WHERE suspendido=0 AND role='USUARIO' ORDER BY id LIMIT 3").getResultList();
            assertEquals(3,ids.size());
            Long org=((Number)ids.get(0)).longValue(),a=((Number)ids.get(1)).longValue(),b=((Number)ids.get(2)).longValue();
            Long ciudad=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            PartidoAbierto p=new PartidoAbierto();p.setOrganizador(s.entityManager.getReference(User.class,org));p.setCiudad(s.entityManager.getReference(Ciudad.class,ciudad));
            p.setTitulo("TEST14E5G-"+UUID.randomUUID());p.setUbicacion("Fixture aislado");p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setFecha(LocalDate.of(2026,12,22));p.setHoraInicio(LocalTime.of(20,0));p.setHoraFin(LocalTime.of(21,0));p.setCuposTotales(abierta ? 4 : 3);
            p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);p.setEstado(pendiente||abierta?EstadoPartido.ABIERTO:EstadoPartido.COMPLETO);
            p=s.partidos.saveAndFlush(p);
            Long po=participante(p,org,EstadoParticipante.ACEPTADO),pa=participante(p,a,pendiente?EstadoParticipante.PENDIENTE:EstadoParticipante.ACEPTADO),pb=participante(p,b,EstadoParticipante.ACEPTADO);
            PartidoEvento e=new PartidoEvento();e.setPartido(p);e.setActor(p.getOrganizador());e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO);e.setDetalle("Fixture persistencia");s.eventos.saveAndFlush(e);
            assertEquals(1,s.entityManager.createNativeQuery("UPDATE partidos_abiertos SET created_at='2026-12-01 12:00:00', updated_at='2026-12-01 12:00:00' WHERE id=:id").setParameter("id",p.getId()).executeUpdate());
            return new Fixture(p.getId(),org,a,b,pa,pb,po,p.getTitulo(),p.getCuposTotales());
        });
    }
    private void limpiar(Fixture f) {
        s.transactionTemplate.executeWithoutResult(t->{
            assertEquals(f.titulo(),s.entityManager.createNativeQuery("SELECT titulo FROM partidos_abiertos WHERE id=:id AND organizador_id=:org").setParameter("id",f.id()).setParameter("org",f.org()).getSingleResult());
            for(String tabla:List.of("partido_eventos","partido_participantes")) s.entityManager.createNativeQuery("DELETE FROM "+tabla+" WHERE partido_id=:id").setParameter("id",f.id()).executeUpdate();
            assertEquals(1,s.entityManager.createNativeQuery("DELETE FROM partidos_abiertos WHERE id=:id AND organizador_id=:org").setParameter("id",f.id()).setParameter("org",f.org()).executeUpdate());
        });vacias();
    }
    private <T> T proxy(T real,Class<T> tipo) {
        var tx=new TransactionInterceptor();tx.setTransactionManager(s.transactionManager);tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());tx.afterPropertiesSet();
        var p=new ProxyFactory(real);p.setProxyTargetClass(true);p.addAdvice(tx);return tipo.cast(p.getProxy());
    }
    private User identidad(Long id){User u=new User();u.setId(id);return u;}
    private List<List<String>> snapshot() {
        return s.transactionTemplate.execute(t->{
            List<List<String>> resultado=new ArrayList<>();
            for(String tabla:List.of("partidos_abiertos","partido_participantes","partido_eventos")) {
                for(Object obj:s.entityManager.createNativeQuery("SELECT * FROM "+tabla+" ORDER BY id").getResultList()) {
                    List<String> fila=new ArrayList<>();fila.add(tabla);
                    for(Object valor:(Object[])obj) fila.add(Objects.toString(valor,null));
                    resultado.add(fila);
                }
            }
            return resultado;
        });
    }
    private static final class FalloControlado extends RuntimeException {}
    private enum Punto { ANTES_SALIDA, DESPUES_SALIDA, ANTES_REAPERTURA, DESPUES_REAPERTURA }
    private PartidoParticipanteGestionResponse operar(Fixture f, boolean retiro, PartidoEventoRepository auditoria) {
        UserRepository usuarios = new JpaRepositoryFactory(s.entityManager).getRepository(UserRepository.class);
        if(retiro) return proxy(new PartidoParticipanteRetiroService(s.partidos,s.participantes,auditoria,usuarios,CLOCK),PartidoParticipanteRetiroService.class).retirar(identidad(f.a()),f.id());
        return proxy(new PartidoParticipanteExpulsionService(s.partidos,s.participantes,auditoria,usuarios,CLOCK),PartidoParticipanteExpulsionService.class).expulsar(identidad(f.org()),f.id(),f.pa());
    }
    private void ejecutar(boolean retiro, Punto punto) {
        Fixture f=crear(false,false);
        try {
            var antes=snapshot();
            var llamadas=new AtomicInteger();
            int objetivo=(punto==Punto.ANTES_SALIDA || punto==Punto.DESPUES_SALIDA)?1:2;
            boolean despues=(punto==Punto.DESPUES_SALIDA || punto==Punto.DESPUES_REAPERTURA);
            var auditoria=mock(PartidoEventoRepository.class,org.mockito.AdditionalAnswers.delegatesTo(s.eventos));
            var fallo=new FalloControlado();
            doAnswer(inv->{
                int n=llamadas.incrementAndGet();
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                PartidoEvento e=inv.getArgument(0,PartidoEvento.class);
                assertEquals(n==1?(retiro?TipoEventoPartido.PARTICIPANTE_RETIRADO:TipoEventoPartido.PARTICIPANTE_EXPULSADO):TipoEventoPartido.PARTIDO_REABIERTO,e.getTipoEvento());
                Object[] fila=(Object[])s.entityManager.createNativeQuery("SELECT estado,version FROM partidos_abiertos WHERE id=:id").setParameter("id",f.id()).getSingleResult();
                assertEquals("ABIERTO",fila[0]);assertEquals(1L,((Number)fila[1]).longValue());
                assertEquals(retiro?"RETIRADO":"EXPULSADO",s.entityManager.createNativeQuery("SELECT estado FROM partido_participantes WHERE id=:id").setParameter("id",f.pa()).getSingleResult());
                assertEquals(2L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
                assertEquals((long)n,s.eventos.countByPartido_Id(f.id()));
                if(n==objetivo && !despues) throw fallo;
                PartidoEvento guardado=s.eventos.saveAndFlush(e);
                assertNotNull(guardado.getId());
                assertEquals(n+1L,s.eventos.countByPartido_Id(f.id()));
                if(n==objetivo && despues) throw fallo;
                return guardado;
            }).when(auditoria).saveAndFlush(any(PartidoEvento.class));
            assertSame(fallo,assertThrows(FalloControlado.class,()->operar(f,retiro,auditoria)));
            assertEquals(objetivo,llamadas.get());
            // Fresh transaction: compare every column, including timestamps and history.
            assertEquals(antes,snapshot());
            // Retry with the real repository. The rolled-back action must remain executable.
            PartidoParticipanteGestionResponse r=operar(f,retiro,s.eventos);
            assertEquals(retiro?EstadoParticipante.RETIRADO:EstadoParticipante.EXPULSADO,r.estado());
            assertEquals(EstadoPartido.ABIERTO,r.estadoPartido());
            assertEquals(1L,r.version().longValue());assertEquals(2L,r.jugadoresAceptados());assertEquals(1L,r.cuposDisponibles());
            s.transactionTemplate.executeWithoutResult(t->{
                PartidoAbierto p=s.partidos.findById(f.id()).orElseThrow();
                assertEquals(EstadoPartido.ABIERTO,p.getEstado());assertEquals(1L,p.getVersion().longValue());
                assertEquals(r.estado(),s.participantes.findById(f.pa()).orElseThrow().getEstado());
                assertEquals(3L,s.participantes.count());assertEquals(2L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
                List<?> tipos=s.entityManager.createNativeQuery("SELECT tipo_evento FROM partido_eventos WHERE partido_id=:id ORDER BY id").setParameter("id",f.id()).getResultList();
                assertEquals(List.of("PARTIDO_CREADO",retiro?"PARTICIPANTE_RETIRADO":"PARTICIPANTE_EXPULSADO","PARTIDO_REABIERTO"),tipos);
            });
            System.out.println("14C2E5G_ROLLBACK_OK | "+(retiro?"RETIRO":"EXPULSION")+" | "+punto);
        } finally { limpiar(f); }
    }
    @Test void retiroAntesEventoSalida() { ejecutar(true,Punto.ANTES_SALIDA); }
    @Test void retiroDespuesEventoSalida() { ejecutar(true,Punto.DESPUES_SALIDA); }
    @Test void retiroAntesEventoReapertura() { ejecutar(true,Punto.ANTES_REAPERTURA); }
    @Test void retiroDespuesEventoReapertura() { ejecutar(true,Punto.DESPUES_REAPERTURA); }
    @Test void expulsionAntesEventoSalida() { ejecutar(false,Punto.ANTES_SALIDA); }
    @Test void expulsionDespuesEventoSalida() { ejecutar(false,Punto.DESPUES_SALIDA); }
    @Test void expulsionAntesEventoReapertura() { ejecutar(false,Punto.ANTES_REAPERTURA); }
    @Test void expulsionDespuesEventoReapertura() { ejecutar(false,Punto.DESPUES_REAPERTURA); }
}
