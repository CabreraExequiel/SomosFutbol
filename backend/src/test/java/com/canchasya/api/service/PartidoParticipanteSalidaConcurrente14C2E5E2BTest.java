package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoInscripcionRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoParticipanteSalidaConcurrente14C2E5E2BTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"),ZoneId.of("America/Argentina/Buenos_Aires"));
    private enum Op { RETIRO, EXPULSION, ACEPTAR, RECHAZAR, RETIRO_B, EXPULSION_B, INSCRIBIR }
    private enum Resultado { COMMIT, CONFLICTO, ROLLBACK }
    private static final class FalloControlado extends RuntimeException {}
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
    private Fixture crear(boolean pendiente,boolean directa) {
        vacias();
        return s.transactionTemplate.execute(t->{
            List<?> ids=s.entityManager.createNativeQuery("SELECT id FROM users WHERE suspendido=0 AND role='USUARIO' ORDER BY id LIMIT 3").getResultList();
            assertEquals(3,ids.size());
            Long org=((Number)ids.get(0)).longValue(),a=((Number)ids.get(1)).longValue(),b=((Number)ids.get(2)).longValue();
            Long ciudad=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            PartidoAbierto p=new PartidoAbierto();p.setOrganizador(s.entityManager.getReference(User.class,org));p.setCiudad(s.entityManager.getReference(Ciudad.class,ciudad));
            p.setTitulo("TEST14E5E2B-"+UUID.randomUUID());p.setUbicacion("Fixture aislado");p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setFecha(LocalDate.of(2026,12,22));p.setHoraInicio(LocalTime.of(20,0));p.setHoraFin(LocalTime.of(21,0));p.setCuposTotales(3);
            p.setTipoInscripcion(directa?TipoInscripcionPartido.DIRECTA:TipoInscripcionPartido.APROBACION);p.setEstado(pendiente?EstadoPartido.ABIERTO:EstadoPartido.COMPLETO);
            p=s.partidos.saveAndFlush(p);
            Long po=participante(p,org,EstadoParticipante.ACEPTADO),pa=participante(p,a,pendiente?EstadoParticipante.PENDIENTE:EstadoParticipante.ACEPTADO),pb=participante(p,b,EstadoParticipante.ACEPTADO);
            PartidoEvento e=new PartidoEvento();e.setPartido(p);e.setActor(p.getOrganizador());e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO);e.setDetalle("Fixture concurrencia");s.eventos.saveAndFlush(e);
            assertEquals(1,s.entityManager.createNativeQuery("UPDATE partidos_abiertos SET created_at='2026-12-01 12:00:00', updated_at='2026-12-01 12:00:00' WHERE id=:id").setParameter("id",p.getId()).executeUpdate());
            return new Fixture(p.getId(),org,a,b,pa,pb,po,p.getTitulo(),3);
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
    private Runnable operacion(Op op,Fixture f,PartidoAbiertoRepository partidos,PartidoEventoRepository eventos) {
        UserRepository users=new JpaRepositoryFactory(s.entityManager).getRepository(UserRepository.class);
        return switch(op) {
            case RETIRO,RETIRO_B -> {var svc=proxy(new PartidoParticipanteRetiroService(partidos,s.participantes,eventos,users,CLOCK),PartidoParticipanteRetiroService.class);yield ()->svc.retirar(identidad(op==Op.RETIRO?f.a():f.b()),f.id());}
            case EXPULSION,EXPULSION_B -> {var svc=proxy(new PartidoParticipanteExpulsionService(partidos,s.participantes,eventos,users,CLOCK),PartidoParticipanteExpulsionService.class);yield ()->svc.expulsar(identidad(f.org()),f.id(),op==Op.EXPULSION?f.pa():f.pb());}
            case ACEPTAR,RECHAZAR -> {var svc=proxy(new PartidoParticipanteDecisionService(partidos,s.participantes,eventos,users,CLOCK),PartidoParticipanteDecisionService.class);yield ()->{if(op==Op.ACEPTAR)svc.aceptar(identidad(f.org()),f.id(),f.pa());else svc.rechazar(identidad(f.org()),f.id(),f.pa());};}
            case INSCRIBIR -> {var svc=proxy(new PartidoInscripcionService(partidos,s.participantes,eventos,users,CLOCK),PartidoInscripcionService.class);yield ()->svc.inscribir(identidad(f.a()),f.id(),new PartidoInscripcionRequest(PosicionJugador.DEFENSOR));}
        };
    }
    private Resultado ejecutar(Runnable op) {
        try {op.run();return Resultado.COMMIT;}catch(FalloControlado e){return Resultado.ROLLBACK;}catch(ApiException e){assertEquals(HttpStatus.CONFLICT,e.getStatus());return Resultado.CONFLICTO;}
    }
    private void esperar(CountDownLatch latch)throws InterruptedException{assertTrue(latch.await(10,TimeUnit.SECONDS),"Latch agotado");}
    private long conexion() {
        assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
        assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
        return ((Number)s.entityManager.createNativeQuery("SELECT CONNECTION_ID()").getSingleResult()).longValue();
    }
    private void verificar(Fixture f,EstadoParticipante a,EstadoParticipante b,long version,TipoEventoPartido... tipos) {
        s.transactionTemplate.executeWithoutResult(t->{
            PartidoAbierto p=s.partidos.findById(f.id()).orElseThrow();assertEquals(f.titulo(),p.getTitulo());assertEquals(version,p.getVersion().longValue());
            assertEquals(LocalDateTime.of(2026,12,1,12,0),p.getCreatedAt());
            assertEquals(a,s.participantes.findById(f.pa()).orElseThrow().getEstado());assertEquals(b,s.participantes.findById(f.pb()).orElseThrow().getEstado());
            assertEquals(EstadoParticipante.ACEPTADO,s.participantes.findById(f.po()).orElseThrow().getEstado());assertEquals(3L,s.participantes.count());
            long aceptados=1+(a==EstadoParticipante.ACEPTADO?1:0)+(b==EstadoParticipante.ACEPTADO?1:0);
            assertEquals(aceptados,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
            assertEquals(aceptados==f.cupos()?EstadoPartido.COMPLETO:EstadoPartido.ABIERTO,p.getEstado());
            List<String> esperados=new ArrayList<>();esperados.add("PARTIDO_CREADO");for(var tipo:tipos)esperados.add(tipo.name());
            List<?> reales=s.entityManager.createNativeQuery("SELECT tipo_evento FROM partido_eventos WHERE partido_id=:id ORDER BY id").setParameter("id",f.id()).getResultList();assertEquals(esperados,reales);
            assertEquals(esperados.size(),s.eventos.countByPartido_Id(f.id()));
        });
    }
    private void carrera(boolean pendiente,boolean directa,Op primera,Op segunda,boolean rollback,Resultado resultadoB,EstadoParticipante a,EstadoParticipante b,long version,TipoEventoPartido... tipos)throws Exception {
        Fixture f=crear(pendiente,directa);ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch guardada=new CountDownLatch(1),intenta=new CountDownLatch(1),liberar=new CountDownLatch(1);
        AtomicBoolean primeraVez=new AtomicBoolean(true);AtomicLong connA=new AtomicLong(),connB=new AtomicLong();
        try {
            verificar(f,pendiente?EstadoParticipante.PENDIENTE:EstadoParticipante.ACEPTADO,EstadoParticipante.ACEPTADO,0);
            PartidoEventoRepository eventosA=mock(PartidoEventoRepository.class,org.mockito.AdditionalAnswers.delegatesTo(s.eventos));
            doAnswer(inv->{PartidoEvento e=s.eventos.saveAndFlush(inv.getArgument(0,PartidoEvento.class));assertNotNull(e.getId());
                if(primeraVez.compareAndSet(true,false)){connA.set(conexion());guardada.countDown();esperar(liberar);if(rollback)throw new FalloControlado();}return e;
            }).when(eventosA).saveAndFlush(any(PartidoEvento.class));
            PartidoAbiertoRepository partidosB=mock(PartidoAbiertoRepository.class,org.mockito.AdditionalAnswers.delegatesTo(s.partidos));
            doAnswer(inv->{connB.set(conexion());s.entityManager.createNativeQuery("SET SESSION innodb_lock_wait_timeout = 5").executeUpdate();intenta.countDown();return s.partidos.findByIdForUpdate(inv.getArgument(0,Long.class));}).when(partidosB).findByIdForUpdate(f.id());
            Runnable opA=operacion(primera,f,s.partidos,eventosA),opB=operacion(segunda,f,partidosB,s.eventos);
            Future<Resultado> fa=pool.submit(()->ejecutar(opA));esperar(guardada);
            Future<Resultado> fb=pool.submit(()->ejecutar(opB));esperar(intenta);
            assertNotEquals(connA.get(),connB.get(),"Conexiones JDBC distintas");
            assertThrows(TimeoutException.class,()->fb.get(500,TimeUnit.MILLISECONDS),"B debe esperar el bloqueo de A");
            liberar.countDown();assertEquals(rollback?Resultado.ROLLBACK:Resultado.COMMIT,fa.get(15,TimeUnit.SECONDS));assertEquals(resultadoB,fb.get(15,TimeUnit.SECONDS));
            verificar(f,a,b,version,tipos);
            System.out.println("14C2E5E2B_OK | "+primera+" / "+segunda+" | "+(rollback?"ROLLBACK":"COMMIT")+" / "+resultadoB);
        }finally{
            liberar.countDown();pool.shutdown();if(!pool.awaitTermination(30,TimeUnit.SECONDS)){pool.shutdownNow();if(!pool.awaitTermination(15,TimeUnit.SECONDS))throw new IllegalStateException("Hilos activos; fixture conservado");}
            limpiar(f);
        }
    }
    private static final EstadoParticipante A=EstadoParticipante.ACEPTADO,R=EstadoParticipante.RETIRADO,E=EstadoParticipante.EXPULSADO,J=EstadoParticipante.RECHAZADO;
    private static final TipoEventoPartido RT=TipoEventoPartido.PARTICIPANTE_RETIRADO,EX=TipoEventoPartido.PARTICIPANTE_EXPULSADO,RE=TipoEventoPartido.PARTIDO_REABIERTO,AC=TipoEventoPartido.PARTICIPANTE_ACEPTADO,CO=TipoEventoPartido.PARTIDO_COMPLETO,RJ=TipoEventoPartido.PARTICIPANTE_RECHAZADO;
    @Test void retiroDuplicado()throws Exception{carrera(false,false,Op.RETIRO,Op.RETIRO,false,Resultado.CONFLICTO,R,A,1,RT,RE);}
    @Test void expulsionDuplicada()throws Exception{carrera(false,false,Op.EXPULSION,Op.EXPULSION,false,Resultado.CONFLICTO,E,A,1,EX,RE);}
    @Test void retiroGanaExpulsion()throws Exception{carrera(false,false,Op.RETIRO,Op.EXPULSION,false,Resultado.CONFLICTO,R,A,1,RT,RE);}
    @Test void expulsionGanaRetiro()throws Exception{carrera(false,false,Op.EXPULSION,Op.RETIRO,false,Resultado.CONFLICTO,E,A,1,EX,RE);}
    @Test void retiroPendienteGanaAceptacion()throws Exception{carrera(true,false,Op.RETIRO,Op.ACEPTAR,false,Resultado.CONFLICTO,R,A,1,RT);}
    @Test void aceptacionYRetiro()throws Exception{carrera(true,false,Op.ACEPTAR,Op.RETIRO,false,Resultado.COMMIT,R,A,2,AC,CO,RT,RE);}
    @Test void retiroGanaRechazo()throws Exception{carrera(true,false,Op.RETIRO,Op.RECHAZAR,false,Resultado.CONFLICTO,R,A,1,RT);}
    @Test void rechazoGanaRetiro()throws Exception{carrera(true,false,Op.RECHAZAR,Op.RETIRO,false,Resultado.CONFLICTO,J,A,1,RJ);}
    @Test void dosRetirosUnaReapertura()throws Exception{carrera(false,false,Op.RETIRO,Op.RETIRO_B,false,Resultado.COMMIT,R,R,2,RT,RE,RT);}
    @Test void retiroYReinscripcionDirecta()throws Exception{carrera(false,true,Op.RETIRO,Op.INSCRIBIR,false,Resultado.COMMIT,A,A,2,RT,RE,AC,CO);}
    @Test void expulsionImpideReinscripcion()throws Exception{carrera(false,true,Op.EXPULSION,Op.INSCRIBIR,false,Resultado.CONFLICTO,E,A,1,EX,RE);}
    @Test void retiroRevierteExpulsionConfirma()throws Exception{carrera(false,false,Op.RETIRO,Op.EXPULSION,true,Resultado.COMMIT,E,A,1,EX,RE);}
    @Test void expulsionRevierteRetiroConfirma()throws Exception{carrera(false,false,Op.EXPULSION,Op.RETIRO,true,Resultado.COMMIT,R,A,1,RT,RE);}
}
