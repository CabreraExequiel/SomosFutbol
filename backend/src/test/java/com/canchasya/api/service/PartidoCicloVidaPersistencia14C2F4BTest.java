package com.canchasya.api.service;
import com.canchasya.api.dto.*;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import com.canchasya.api.exception.ApiException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.math.BigDecimal;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoCicloVidaPersistencia14C2F4BTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private record Fixture(Long id, Long uid, String titulo, Long participante) {}
    @BeforeAll static void iniciar() throws Exception { s = new PartidoJpaTestSupport14B1(); vacias(); }
    @AfterAll static void cerrar() { if(s!=null) { try { vacias(); } finally { s.close(); } } }
    private static void vacias() { s.transactionTemplate.executeWithoutResult(t -> {
        assertEquals(0L,s.partidos.count()); assertEquals(0L,s.participantes.count()); assertEquals(0L,s.eventos.count());
    }); }
    private Fixture crear() { return s.transactionTemplate.execute(t -> {
        Long uid=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM users WHERE suspendido=0").getSingleResult()).longValue();
        Long cid=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
        User u=s.entityManager.find(User.class,uid);
        PartidoAbierto p=new PartidoAbierto(); p.setOrganizador(u); p.setCiudad(s.entityManager.getReference(Ciudad.class,cid));
        p.setTitulo("TEST14F4B-"+UUID.randomUUID()); p.setDescripcion("Fixture ciclo de vida"); p.setUbicacion("Sintetica");
        p.setModalidad(ModalidadPartido.FUTBOL_5); p.setEstado(EstadoPartido.ABIERTO); p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        p.setFecha(LocalDate.of(2026,12,5)); p.setHoraInicio(LocalTime.of(12,0)); p.setHoraFin(LocalTime.of(13,0));
        p.setCuposTotales(10); p.setPrecioPorJugador(new BigDecimal("50.00")); p=s.partidos.saveAndFlush(p);
        PartidoParticipante pp=new PartidoParticipante(); pp.setPartido(p); pp.setUsuario(u); pp.setEstado(EstadoParticipante.ACEPTADO); pp.setPosicionPreferida(PosicionJugador.CUALQUIERA); pp=s.participantes.saveAndFlush(pp);
        PartidoEvento e=new PartidoEvento(); e.setPartido(p); e.setActor(u); e.setTipoEvento(TipoEventoPartido.PARTIDO_CREADO); e.setDetalle("Fixture ciclo de vida"); s.eventos.saveAndFlush(e);
        return new Fixture(p.getId(),uid,p.getTitulo(),pp.getId());
    }); }
    private <T> T proxy(T real, Class<T> tipo) {
        TransactionInterceptor tx=new TransactionInterceptor(); tx.setTransactionManager(s.transactionManager); tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource()); tx.afterPropertiesSet();
        ProxyFactory pf=new ProxyFactory(real); pf.setProxyTargetClass(true); pf.addAdvice(tx); return tipo.cast(pf.getProxy());
    }
    private void verificar(Fixture f, EstadoPartido estado, long version, String evento, long cantidad) {
        s.transactionTemplate.executeWithoutResult(t -> {
            PartidoAbierto p=s.partidos.findById(f.id()).orElseThrow(); assertEquals(estado,p.getEstado()); assertEquals(version,p.getVersion().longValue()); assertEquals(f.titulo(),p.getTitulo());
            assertEquals(1L,s.participantes.count()); PartidoParticipante pp=s.participantes.findById(f.participante()).orElseThrow(); assertEquals(EstadoParticipante.ACEPTADO,pp.getEstado()); assertEquals(f.uid(),pp.getUsuario().getId()); assertEquals(PosicionJugador.CUALQUIERA,pp.getPosicionPreferida());
            assertEquals(cantidad,s.eventos.countByPartido_Id(f.id()));
            Object[] fila=(Object[])s.entityManager.createNativeQuery("SELECT actor_id, usuario_afectado_id, detalle FROM partido_eventos WHERE partido_id=:id AND tipo_evento=:tipo").setParameter("id",f.id()).setParameter("tipo",evento).getSingleResult();
            assertEquals(f.uid().longValue(),((Number)fila[0]).longValue()); assertNull(fila[1]); assertNotNull(fila[2]);
        });
    }
    private void limpiar(Fixture f) { s.transactionTemplate.executeWithoutResult(t -> {
        assertEquals(f.titulo(),s.entityManager.createNativeQuery("SELECT titulo FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid").setParameter("id",f.id()).setParameter("uid",f.uid()).getSingleResult());
        for(String tabla:new String[]{"partido_eventos","partido_participantes"}) s.entityManager.createNativeQuery("DELETE FROM "+tabla+" WHERE partido_id=:id").setParameter("id",f.id()).executeUpdate();
        assertEquals(1,s.entityManager.createNativeQuery("DELETE FROM partidos_abiertos WHERE id=:id AND organizador_id=:uid").setParameter("id",f.id()).setParameter("uid",f.uid()).executeUpdate());
    }); vacias(); }
    @Test void cicloCompletoPersistidoSinDuplicados() {
        Fixture f=crear(); try {
            User principal=new User(); principal.setId(f.uid()); principal.setSuspendido(false);
            UserRepository usuarios=new JpaRepositoryFactory(s.entityManager).getRepository(UserRepository.class);
            PartidoInicioService inicio=proxy(new PartidoInicioService(s.partidos,s.participantes,s.eventos,usuarios,CLOCK),PartidoInicioService.class);
            PartidoFinalizacionService fin=proxy(new PartidoFinalizacionService(s.partidos,s.participantes,s.eventos,usuarios,CLOCK),PartidoFinalizacionService.class);
            verificar(f,EstadoPartido.ABIERTO,0L,"PARTIDO_CREADO",1L);
            assertEquals(1L,inicio.iniciar(principal,f.id(),new PartidoIniciarRequest(0L,true)).version().longValue());
            verificar(f,EstadoPartido.EN_CURSO,1L,"PARTIDO_INICIADO",2L);
            assertEquals(HttpStatus.CONFLICT,assertThrows(ApiException.class,()->inicio.iniciar(principal,f.id(),new PartidoIniciarRequest(1L,true))).getStatus());
            verificar(f,EstadoPartido.EN_CURSO,1L,"PARTIDO_INICIADO",2L);
            assertEquals(2L,fin.finalizar(principal,f.id(),new PartidoFinalizarRequest(1L,true)).version().longValue());
            verificar(f,EstadoPartido.FINALIZADO,2L,"PARTIDO_FINALIZADO",3L);
            verificar(f,EstadoPartido.FINALIZADO,2L,"PARTIDO_INICIADO",3L);
            assertEquals(HttpStatus.CONFLICT,assertThrows(ApiException.class,()->fin.finalizar(principal,f.id(),new PartidoFinalizarRequest(2L,true))).getStatus());
            verificar(f,EstadoPartido.FINALIZADO,2L,"PARTIDO_FINALIZADO",3L);
        } finally { limpiar(f); }
    }
}
