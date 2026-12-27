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
class PartidoInscripcionDecisionConcurrente14C2E6ATest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-13T15:00:00Z"),ZoneId.of("America/Argentina/Buenos_Aires"));
    private enum Op { INSCRIBIR_A, INSCRIBIR_B, ACEPTAR_A, ACEPTAR_B, RECHAZAR_A, RECHAZAR_B }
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
    private Fixture crear(boolean pendientes,boolean directa,int cupos) {
        vacias();
        return s.transactionTemplate.execute(t->{
            List<?> ids=s.entityManager.createNativeQuery("SELECT id FROM users WHERE suspendido=0 AND role='USUARIO' ORDER BY id LIMIT 3").getResultList();
            assertEquals(3,ids.size());
            Long org=((Number)ids.get(0)).longValue(),a=((Number)ids.get(1)).longValue(),b=((Number)ids.get(2)).longValue();
            Long ciudad=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            PartidoAbierto p=new PartidoAbierto();p.setOrganizador(s.entityManager.getReference(User.class,org));p.setCiudad(s.entityManager.getReference(Ciudad.class,ciudad));
            p.setTitulo("TEST14E6A-"+UUID.randomUUID());p.setUbicacion("Fixture aislado");p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setFecha(LocalDate.of(2026,12,22));p.setHoraInicio(LocalTime.of(20,0));p.setHoraFin(LocalTime.of(21,0));p.setCuposTotales(cupos);
            p.setTipoInscripcion(directa?TipoInscripcionPartido.DIRECTA:TipoInscripcionPartido.APROBACION);p.setEstado(EstadoPartido.ABIERTO);
            p=s.partidos.saveAndFlush(p);
            Long po=participante(p,org,EstadoParticipante.ACEPTADO),pa=pendientes?participante(p,a,EstadoParticipante.PENDIENTE):null,pb=pendientes?participante(p,b,EstadoParticipante.PENDIENTE):null;
            PartidoEvento e=new PartidoEvento();e.setPartido(p);e.setActor(p.getOrganizador());e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO);e.setDetalle("Fixture concurrencia");s.eventos.saveAndFlush(e);
            assertEquals(1,s.entityManager.createNativeQuery("UPDATE partidos_abiertos SET created_at='2026-12-01 12:00:00', updated_at='2026-12-01 12:00:00' WHERE id=:id").setParameter("id",p.getId()).executeUpdate());
            return new Fixture(p.getId(),org,a,b,pa,pb,po,p.getTitulo(),cupos);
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
            case INSCRIBIR_A,INSCRIBIR_B -> {var svc=proxy(new PartidoInscripcionService(partidos,s.participantes,eventos,users,CLOCK),PartidoInscripcionService.class);yield ()->svc.inscribir(identidad(op==Op.INSCRIBIR_A?f.a():f.b()),f.id(),new PartidoInscripcionRequest(PosicionJugador.DEFENSOR));}
            case ACEPTAR_A,ACEPTAR_B,RECHAZAR_A,RECHAZAR_B -> {var svc=proxy(new PartidoParticipanteDecisionService(partidos,s.participantes,eventos,users,CLOCK),PartidoParticipanteDecisionService.class);yield ()->{switch(op){case ACEPTAR_A -> svc.aceptar(identidad(f.org()),f.id(),f.pa());case ACEPTAR_B -> svc.aceptar(identidad(f.org()),f.id(),f.pb());case RECHAZAR_A -> svc.rechazar(identidad(f.org()),f.id(),f.pa());case RECHAZAR_B -> svc.rechazar(identidad(f.org()),f.id(),f.pb());default -> throw new AssertionError(op);}};}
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
            verificarParticipante(f.id(),f.a(),f.pa(),a);
            verificarParticipante(f.id(),f.b(),f.pb(),b);
            verificarParticipante(f.id(),f.org(),f.po(),EstadoParticipante.ACEPTADO);
            assertEquals(1L+(a==null?0:1)+(b==null?0:1),s.participantes.count());
            long aceptados=1+(a==EstadoParticipante.ACEPTADO?1:0)+(b==EstadoParticipante.ACEPTADO?1:0);
            assertEquals(aceptados,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
            assertEquals(aceptados==f.cupos()?EstadoPartido.COMPLETO:EstadoPartido.ABIERTO,p.getEstado());
            List<String> esperados=new ArrayList<>();esperados.add("PARTIDO_CREADO");for(var tipo:tipos)esperados.add(tipo.name());
            List<?> reales=s.entityManager.createNativeQuery("SELECT tipo_evento FROM partido_eventos WHERE partido_id=:id ORDER BY id").setParameter("id",f.id()).getResultList();assertEquals(esperados,reales);
            assertEquals(esperados.size(),s.eventos.countByPartido_Id(f.id()));
        });
    }
    private void verificarParticipante(Long partido,Long usuario,Long idOriginal,EstadoParticipante esperado){
        var fila=s.participantes.findByPartido_IdAndUsuario_Id(partido,usuario);
        if(esperado==null){assertTrue(fila.isEmpty());return;}
        var p=fila.orElseThrow();assertEquals(esperado,p.getEstado());
        if(idOriginal!=null)assertEquals(idOriginal,p.getId());
    }
    private void carrera(boolean pendientes,boolean directa,int cupos,Op primera,Op segunda,boolean rollback,Resultado resultadoB,EstadoParticipante a,EstadoParticipante b,long version,TipoEventoPartido... tipos)throws Exception {
        Fixture f=crear(pendientes,directa,cupos);ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch guardada=new CountDownLatch(1),intenta=new CountDownLatch(1),liberar=new CountDownLatch(1);
        AtomicBoolean primeraVez=new AtomicBoolean(true);AtomicLong connA=new AtomicLong(),connB=new AtomicLong();
        try {
            verificar(f,pendientes?EstadoParticipante.PENDIENTE:null,pendientes?EstadoParticipante.PENDIENTE:null,0);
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
            System.out.println("14C2E6A_OK | "+primera+" / "+segunda+" | "+(rollback?"ROLLBACK":"COMMIT")+" / "+resultadoB);
        }finally{
            liberar.countDown();pool.shutdown();if(!pool.awaitTermination(30,TimeUnit.SECONDS)){pool.shutdownNow();if(!pool.awaitTermination(15,TimeUnit.SECONDS))throw new IllegalStateException("Hilos activos; fixture conservado");}
            limpiar(f);
        }
    }
    private static final EstadoParticipante A=EstadoParticipante.ACEPTADO,P=EstadoParticipante.PENDIENTE,J=EstadoParticipante.RECHAZADO;
    private static final TipoEventoPartido AC=TipoEventoPartido.PARTICIPANTE_ACEPTADO,CO=TipoEventoPartido.PARTIDO_COMPLETO,RJ=TipoEventoPartido.PARTICIPANTE_RECHAZADO,SO=TipoEventoPartido.SOLICITUD_ENVIADA;
    @Test void ultimoCupoDirecto()throws Exception{carrera(false,true,2,Op.INSCRIBIR_A,Op.INSCRIBIR_B,false,Resultado.CONFLICTO,A,null,1,AC,CO);}
    @Test void ultimoCupoDirectoRollback()throws Exception{carrera(false,true,2,Op.INSCRIBIR_A,Op.INSCRIBIR_B,true,Resultado.COMMIT,null,A,1,AC,CO);}
    @Test void dosCuposDirectos()throws Exception{carrera(false,true,3,Op.INSCRIBIR_A,Op.INSCRIBIR_B,false,Resultado.COMMIT,A,A,2,AC,AC,CO);}
    @Test void duplicadoDirectoConCupo()throws Exception{carrera(false,true,3,Op.INSCRIBIR_A,Op.INSCRIBIR_A,false,Resultado.CONFLICTO,A,null,1,AC);}
    @Test void dosSolicitudesUnCupo()throws Exception{carrera(false,false,2,Op.INSCRIBIR_A,Op.INSCRIBIR_B,false,Resultado.COMMIT,P,P,2,SO,SO);}
    @Test void solicitudDuplicada()throws Exception{carrera(false,false,2,Op.INSCRIBIR_A,Op.INSCRIBIR_A,false,Resultado.CONFLICTO,P,null,1,SO);}
    @Test void ultimoCupoAprobacion()throws Exception{carrera(true,false,2,Op.ACEPTAR_A,Op.ACEPTAR_B,false,Resultado.CONFLICTO,A,P,1,AC,CO);}
    @Test void ultimoCupoAprobacionRollback()throws Exception{carrera(true,false,2,Op.ACEPTAR_A,Op.ACEPTAR_B,true,Resultado.COMMIT,P,A,1,AC,CO);}
    @Test void aceptarLuegoRechazarMismo()throws Exception{carrera(true,false,3,Op.ACEPTAR_A,Op.RECHAZAR_A,false,Resultado.CONFLICTO,A,P,1,AC);}
    @Test void rechazarLuegoAceptarMismo()throws Exception{carrera(true,false,3,Op.RECHAZAR_A,Op.ACEPTAR_A,false,Resultado.CONFLICTO,J,P,1,RJ);}
    @Test void aceptarUltimoYRechazarOtro()throws Exception{carrera(true,false,2,Op.ACEPTAR_A,Op.RECHAZAR_B,false,Resultado.COMMIT,A,J,2,AC,CO,RJ);}
    @Test void rechazarDuplicado()throws Exception{carrera(true,false,3,Op.RECHAZAR_A,Op.RECHAZAR_A,false,Resultado.CONFLICTO,J,P,1,RJ);}
}
