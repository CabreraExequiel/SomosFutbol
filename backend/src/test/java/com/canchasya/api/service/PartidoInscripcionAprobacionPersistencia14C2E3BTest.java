package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named="sf.partidos.jpa.test",matches="true")
class PartidoInscripcionAprobacionPersistencia14C2E3BTest {
    private static PartidoJpaTestSupport14B1 s;
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-07T15:00:00Z"),ZoneId.of("America/Argentina/Buenos_Aires"));
    private record Fixture(Long id, Long jugador, String titulo, Long anterior) {}
    private record Estado(Long version, EstadoPartido estado, LocalDateTime actualizado, long aceptados, long eventos, Long participanteId, EstadoParticipante estadoParticipante, PosicionJugador posicion, LocalDateTime creadoParticipante, LocalDateTime actualizadoParticipante) {}
    private static class Fallo extends RuntimeException {}
    @BeforeAll static void iniciar() throws Exception { s=new PartidoJpaTestSupport14B1(); vacias(); }
    @AfterAll static void cerrar() { if(s!=null) { try { vacias(); } finally { s.close(); } } }
    private static void vacias() { s.transactionTemplate.executeWithoutResult(t->{assertEquals(0L,s.partidos.count());assertEquals(0L,s.participantes.count());assertEquals(0L,s.eventos.count());}); }
    private Fixture crear(int cupos, boolean retirado) {
        return s.transactionTemplate.execute(t->{
            List<?> ids=s.entityManager.createNativeQuery("SELECT id FROM users WHERE suspendido=0 AND role='USUARIO' ORDER BY id LIMIT 2").getResultList();
            assertEquals(2,ids.size(),"Se necesitan dos usuarios activos en la base aislada");
            Long organizador=((Number)ids.get(0)).longValue(), jugador=((Number)ids.get(1)).longValue();
            Long ciudad=((Number)s.entityManager.createNativeQuery("SELECT MIN(id) FROM ciudades").getSingleResult()).longValue();
            PartidoAbierto p=new PartidoAbierto();
            p.setOrganizador(s.entityManager.getReference(User.class,organizador));p.setCiudad(s.entityManager.getReference(Ciudad.class,ciudad));
            p.setTitulo("TEST14E3B-"+UUID.randomUUID());p.setUbicacion("Fixture aislado");p.setModalidad(ModalidadPartido.FUTBOL_5);
            p.setFecha(LocalDate.of(2026,12,15));p.setHoraInicio(LocalTime.of(20,0));p.setHoraFin(LocalTime.of(21,0));
            p.setCuposTotales(cupos);p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);p.setEstado(EstadoPartido.ABIERTO);
            p=s.partidos.saveAndFlush(p);
            PartidoParticipante pp=new PartidoParticipante();pp.setPartido(p);pp.setUsuario(p.getOrganizador());pp.setEstado(EstadoParticipante.ACEPTADO);pp.setPosicionPreferida(PosicionJugador.CUALQUIERA);s.participantes.saveAndFlush(pp);
            Long anterior=null;
            if(retirado){PartidoParticipante r=new PartidoParticipante();r.setPartido(p);r.setUsuario(s.entityManager.getReference(User.class,jugador));r.setEstado(EstadoParticipante.RETIRADO);r.setPosicionPreferida(PosicionJugador.ARQUERO);anterior=s.participantes.saveAndFlush(r).getId();}
            // Fixture historico determinista: no depender de la precision del reloj JDBC.
            assertEquals(1,s.entityManager.createNativeQuery("UPDATE partidos_abiertos SET created_at='2026-12-01 12:00:00', updated_at='2026-12-01 12:00:00' WHERE id=:id").setParameter("id",p.getId()).executeUpdate());
            if(retirado){assertEquals(1,s.entityManager.createNativeQuery("UPDATE partido_participantes SET created_at='2026-12-01 12:00:00', updated_at='2026-12-01 12:00:00' WHERE id=:id").setParameter("id",anterior).executeUpdate());}
            return new Fixture(p.getId(),jugador,p.getTitulo(),anterior);
        });
    }
    private Estado leer(Fixture f){return s.transactionTemplate.execute(t->{
        PartidoAbierto p=s.partidos.findById(f.id()).orElseThrow();
        PartidoParticipante r=s.participantes.findByPartido_IdAndUsuario_Id(f.id(),f.jugador()).orElse(null);
        return new Estado(p.getVersion(),p.getEstado(),p.getUpdatedAt(),s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO),s.eventos.countByPartido_Id(f.id()),r==null?null:r.getId(),r==null?null:r.getEstado(),r==null?null:r.getPosicionPreferida(),r==null?null:r.getCreatedAt(),r==null?null:r.getUpdatedAt());
    });}
    private void limpiar(Fixture f){s.transactionTemplate.executeWithoutResult(t->{
        assertEquals(f.titulo(),s.entityManager.createNativeQuery("SELECT titulo FROM partidos_abiertos WHERE id=:id").setParameter("id",f.id()).getSingleResult());
        for(String tabla:new String[]{"partido_eventos","partido_participantes","partidos_abiertos"}) s.entityManager.createNativeQuery("DELETE FROM "+tabla+" WHERE "+(tabla.equals("partidos_abiertos")?"id":"partido_id")+"=:id").setParameter("id",f.id()).executeUpdate();
    });vacias();}
    private PartidoInscripcionService servicio(PartidoEventoRepository eventos){
        var factory=new JpaRepositoryFactory(s.entityManager);
        var real=new PartidoInscripcionService(s.partidos,s.participantes,eventos,factory.getRepository(UserRepository.class),CLOCK);
        var tx=new TransactionInterceptor();tx.setTransactionManager(s.transactionManager);tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());tx.afterPropertiesSet();
        var proxy=new ProxyFactory(real);proxy.setProxyTargetClass(true);proxy.addAdvice(tx);return (PartidoInscripcionService)proxy.getProxy();
    }
    private PartidoInscripcionResponse inscribir(Fixture f,PartidoInscripcionService servicio){User u=new User();u.setId(f.jugador());return servicio.inscribir(u,f.id(),new PartidoInscripcionRequest(PosicionJugador.DELANTERO));}
    private void comprobarEventos(Fixture f, boolean retirado) {
        s.transactionTemplate.executeWithoutResult(t -> {

            var filas = s.eventos
                .findByPartido_IdOrderByCreatedAtDescIdDesc(
                    f.id(),
                    org.springframework.data.domain.PageRequest.of(0,10)
                ).getContent();

            assertEquals(1, filas.size());

            var e = filas.get(0);

            assertEquals(
                TipoEventoPartido.SOLICITUD_ENVIADA,
                e.getTipoEvento()
            );

            assertEquals(f.jugador(), e.getActor().getId());
            assertEquals(f.jugador(), e.getUsuarioAfectado().getId());

            assertEquals(
                retirado
                    ? "Nueva solicitud de inscripcion por aprobacion"
                    : "Solicitud de inscripcion por aprobacion",
                e.getDetalle()
            );

            assertEquals(f.id(), e.getPartido().getId());
        });
    }

    private void exito(int cupos, boolean retirado) {

        Fixture f = crear(cupos, retirado);

        try {

            Estado antes = leer(f);

            assertEquals(0L, antes.version().longValue());
            assertEquals(1L, antes.aceptados());

            assertEquals(
                LocalDateTime.of(2026,12,1,12,0),
                antes.actualizado()
            );

            var r = inscribir(f, servicio(s.eventos));

            Estado d = leer(f);

            assertEquals(1L, r.version().longValue());
            assertEquals(r.version(), d.version());

            assertEquals(1L, d.aceptados());
            assertEquals(1L, r.jugadoresAceptados());
            assertEquals(cupos - 1L, r.cuposDisponibles());

            assertEquals(EstadoPartido.ABIERTO, d.estado());
            assertEquals(d.estado(), r.estadoPartido());

            assertEquals(
                EstadoParticipante.PENDIENTE,
                d.estadoParticipante()
            );

            assertEquals(
                EstadoParticipante.PENDIENTE,
                r.estado()
            );

            assertEquals(
                PosicionJugador.DELANTERO,
                d.posicion()
            );

            assertEquals(r.participanteId(), d.participanteId());
            assertEquals(retirado, r.reinscripcion());
            assertEquals(1L, d.eventos());

            assertTrue(
                d.actualizado().isAfter(antes.actualizado()),
                "updated_at del partido debe avanzar"
            );

            if (retirado) {

                assertEquals(
                    f.anterior(),
                    d.participanteId()
                );

                assertEquals(
                    antes.creadoParticipante(),
                    d.creadoParticipante()
                );

                assertTrue(
                    d.actualizadoParticipante()
                        .isAfter(antes.actualizadoParticipante())
                );
            }

            s.transactionTemplate.executeWithoutResult(t -> {

                assertEquals(
                    1L,
                    s.participantes.countByPartido_IdAndEstado(
                        f.id(),
                        EstadoParticipante.PENDIENTE
                    )
                );

                assertEquals(2L, s.participantes.count());
            });

            comprobarEventos(f, retirado);

            System.out.println(
                "14C2E3B_PERSISTENCIA_OK"
                + " | version=" + antes.version()
                + "->" + d.version()
                + " | estado=" + d.estado()
                + " | participante=" + d.estadoParticipante()
                + " | aceptados=" + d.aceptados()
                + " | cupos=" + r.cuposDisponibles()
                + " | reinscripcion=" + retirado
            );

        } finally {

            limpiar(f);
        }
    }

    @Test void solicitudPendienteSinConsumirCupo(){exito(10,false);}
    @Test void solicitudUltimoCupoNoCompleta(){exito(2,false);}
    @Test void reinscripcionConservaId(){exito(10,true);}
    @Test void duplicadoSinEscrituras(){Fixture f=crear(10,false);try{var svc=servicio(s.eventos);inscribir(f,svc);Estado antes=leer(f);assertEquals(HttpStatus.CONFLICT,assertThrows(ApiException.class,()->inscribir(f,svc)).getStatus());assertEquals(antes,leer(f));}finally{limpiar(f);}}
    private void rollback(boolean despues){Fixture f=crear(2,false);try{Estado antes=leer(f);var auditoria=mock(PartidoEventoRepository.class);
        when(auditoria.saveAndFlush(any(PartidoEvento.class))).thenAnswer(inv->{assertTrue(TransactionSynchronizationManager.isActualTransactionActive());assertEquals(Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED),TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());assertEquals(1L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.ACEPTADO));assertEquals(1L,s.participantes.countByPartido_IdAndEstado(f.id(),EstadoParticipante.PENDIENTE));assertEquals(1L,s.partidos.findById(f.id()).orElseThrow().getVersion().longValue());if(despues){s.eventos.saveAndFlush(inv.getArgument(0,PartidoEvento.class));assertEquals(1L,s.eventos.countByPartido_Id(f.id()));}throw new Fallo();});
        assertThrows(Fallo.class,()->inscribir(f,servicio(auditoria)));assertEquals(antes,leer(f));
    }finally{limpiar(f);}}
    @Test void rollbackAntesEvento(){rollback(false);}
    @Test void rollbackDespuesEvento(){rollback(true);}
}