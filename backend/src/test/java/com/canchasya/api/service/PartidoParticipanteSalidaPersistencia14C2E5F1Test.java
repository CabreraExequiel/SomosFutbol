package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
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
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test", matches="true")
class PartidoParticipanteSalidaPersistencia14C2E5F1Test {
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
            p.setTitulo("TEST14E5F1-"+UUID.randomUUID());p.setUbicacion("Fixture aislado");p.setModalidad(ModalidadPartido.FUTBOL_5);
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
    private UserRepository usuarios() {
        return new JpaRepositoryFactory(s.entityManager).getRepository(UserRepository.class);
    }
    private PartidoParticipanteGestionResponse retirar(Fixture f, Long actor) {
        return proxy(new PartidoParticipanteRetiroService(s.partidos,s.participantes,s.eventos,usuarios(),CLOCK),PartidoParticipanteRetiroService.class).retirar(identidad(actor),f.id());
    }
    private PartidoParticipanteGestionResponse expulsar(Fixture f, Long actor, Long participante) {
        return proxy(new PartidoParticipanteExpulsionService(s.partidos,s.participantes,s.eventos,usuarios(),CLOCK),PartidoParticipanteExpulsionService.class).expulsar(identidad(actor),f.id(),participante);
    }
    // Read the committed state through a fresh transaction, not the service's persistence context.
    private void comprobar(Fixture f, PartidoParticipanteGestionResponse r, boolean retiro, boolean reabre) {
        EstadoParticipante estado = retiro ? EstadoParticipante.RETIRADO : EstadoParticipante.EXPULSADO;
        Long actor = retiro ? f.a() : f.org();
        assertEquals(estado,r.estado());
        assertEquals(f.pa(),r.participanteId());
        assertEquals(PosicionJugador.CUALQUIERA,r.posicionPreferida());
        assertEquals(2L,r.jugadoresAceptados());
        assertEquals(0L,r.solicitudesPendientes());
        assertEquals(f.cupos()-2L,r.cuposDisponibles());
        assertEquals(EstadoPartido.ABIERTO,r.estadoPartido());
        assertEquals(1L,r.version().longValue());
        s.transactionTemplate.executeWithoutResult(t->{
            PartidoAbierto p=s.partidos.findById(f.id()).orElseThrow();
            assertEquals(1L,p.getVersion().longValue());assertEquals(EstadoPartido.ABIERTO,p.getEstado());
            assertEquals(f.titulo(),p.getTitulo());assertEquals(f.cupos(),p.getCuposTotales());
            assertEquals(LocalDateTime.of(2026,12,1,12,0),p.getCreatedAt());
            PartidoParticipante a=s.participantes.findById(f.pa()).orElseThrow();
            assertEquals(estado,a.getEstado());assertEquals(f.a(),a.getUsuario().getId());
            assertEquals(f.id(),a.getPartido().getId());assertEquals(PosicionJugador.CUALQUIERA,a.getPosicionPreferida());
            assertEquals(EstadoParticipante.ACEPTADO,s.participantes.findById(f.pb()).orElseThrow().getEstado());
            assertEquals(EstadoParticipante.ACEPTADO,s.participantes.findById(f.po()).orElseThrow().getEstado());
            assertEquals(3L,s.participantes.count());
            assertEquals(2L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));
            assertEquals(0L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.PENDIENTE));
            List<?> eventos=s.entityManager.createNativeQuery("SELECT tipo_evento, actor_id, usuario_afectado_id FROM partido_eventos WHERE partido_id=:id ORDER BY id").setParameter("id",f.id()).getResultList();
            assertEquals(reabre?3:2,eventos.size());
            Object[] salida=(Object[])eventos.get(1);
            assertEquals(retiro?"PARTICIPANTE_RETIRADO":"PARTICIPANTE_EXPULSADO",salida[0]);
            assertEquals(actor.longValue(),((Number)salida[1]).longValue());
            assertEquals(f.a().longValue(),((Number)salida[2]).longValue());
            if(reabre){Object[] e=(Object[])eventos.get(2);assertEquals("PARTIDO_REABIERTO",e[0]);assertEquals(actor.longValue(),((Number)e[1]).longValue());assertNull(e[2]);}
        });
    }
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
    private void sinCambios(HttpStatus esperado, Runnable accion) {
        var antes=snapshot();
        assertEquals(esperado,assertThrows(ApiException.class,accion::run).getStatus());
        assertEquals(antes,snapshot());
    }
    @Test void retiroCompletoPersisteActorYReapertura(){Fixture f=crear(false,false);try{comprobar(f,retirar(f,f.a()),true,true);}finally{limpiar(f);}}
    @Test void retiroPendientePersisteSinConsumirCupo(){Fixture f=crear(true,false);try{comprobar(f,retirar(f,f.a()),true,false);}finally{limpiar(f);}}
    @Test void retiroAceptadoAbiertoNoDuplicaReapertura(){Fixture f=crear(false,true);try{comprobar(f,retirar(f,f.a()),true,false);}finally{limpiar(f);}}
    @Test void expulsionCompletoPersisteActorYAfectado(){Fixture f=crear(false,false);try{comprobar(f,expulsar(f,f.org(),f.pa()),false,true);}finally{limpiar(f);}}
    @Test void expulsionAbiertoNoRegistraReapertura(){Fixture f=crear(false,true);try{comprobar(f,expulsar(f,f.org(),f.pa()),false,false);}finally{limpiar(f);}}
    @Test void retiroDuplicadoConservaTodasLasColumnas(){Fixture f=crear(false,false);try{retirar(f,f.a());sinCambios(HttpStatus.CONFLICT,()->retirar(f,f.a()));}finally{limpiar(f);}}
    @Test void expulsionDuplicadaConservaTodasLasColumnas(){Fixture f=crear(false,false);try{expulsar(f,f.org(),f.pa());sinCambios(HttpStatus.CONFLICT,()->expulsar(f,f.org(),f.pa()));}finally{limpiar(f);}}
    @Test void jugadorNoOrganizadorNoExpulsa(){Fixture f=crear(false,false);try{sinCambios(HttpStatus.FORBIDDEN,()->expulsar(f,f.b(),f.pa()));}finally{limpiar(f);}}
    @Test void organizadorNoPuedeRetirarse(){Fixture f=crear(false,false);try{sinCambios(HttpStatus.CONFLICT,()->retirar(f,f.org()));}finally{limpiar(f);}}
    @Test void solicitudPendienteNoPuedeExpulsarse(){Fixture f=crear(true,false);try{sinCambios(HttpStatus.CONFLICT,()->expulsar(f,f.org(),f.pa()));}finally{limpiar(f);}}
}
