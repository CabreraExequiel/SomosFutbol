package com.canchasya.api.service;

import com.canchasya.api.dto.*;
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

import java.sql.Connection;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.*;
import java.util.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoParticipanteRechazoPersistencia14C2E4F3Test {

    private static PartidoJpaTestSupport14B1 s;

    private PartidoParticipanteDecisionService servicio;

    private final List<Fixture> fixtures =
        new ArrayList<>();


    private static final LocalDateTime CREACION =
        LocalDateTime.of(2026, 12, 1, 12, 0);

    private record Fixture(

        Long partidoId,

        Long organizador,

        Long jugador1,

        Long jugador2,

        Long participanteOrganizador,

        Long participante1,

        Long participante2,

        String nombreJugador1,

        String titulo

    ) {}

    @BeforeAll
    static void iniciar() throws Exception {

        s = new PartidoJpaTestSupport14B1();

        vacias();
    }

    @AfterAll
    static void cerrar() {

        if (s != null) {

            try {

                vacias();

            } finally {

                s.close();
            }
        }
    }

    private static void vacias() {

        s.transactionTemplate.executeWithoutResult(t -> {

            assertEquals(0L, s.partidos.count());

            assertEquals(0L, s.participantes.count());

            assertEquals(0L, s.eventos.count());
        });
    }

    @BeforeEach
    void preparar() {

        vacias();


        servicio = crearServicio(s.partidos);
    }

    @AfterEach
    void limpiar() {

        // Limpiar exclusivamente fixtures de esta prueba.

        for (Fixture f : fixtures) {

            s.transactionTemplate.executeWithoutResult(t -> {

                assertEquals(

                    f.titulo(),

                    s.entityManager.createNativeQuery(
                        "SELECT titulo FROM partidos_abiertos WHERE id=:id"
                    ).setParameter(
                        "id", f.partidoId()
                    ).getSingleResult()
                );

                for (String tabla : List.of(
                    "partido_eventos",
                    "partido_participantes",
                    "partidos_abiertos"
                )) {

                    String columna =
                        tabla.equals("partidos_abiertos")
                            ? "id"
                            : "partido_id";

                    s.entityManager.createNativeQuery(
                        "DELETE FROM " + tabla +
                        " WHERE " + columna + "=:id"
                    ).setParameter(
                        "id", f.partidoId()
                    ).executeUpdate();
                }
            });
        }

        fixtures.clear();

        vacias();
    }

    private PartidoParticipanteDecisionService crearServicio(
        PartidoAbiertoRepository partidos
    ) {

        var factory =
            new JpaRepositoryFactory(s.entityManager);

        var real = new PartidoParticipanteDecisionService(

            partidos,

            s.participantes,
            s.eventos,
            factory.getRepository(UserRepository.class),
            Clock.fixed(Instant.parse("2026-12-08T20:00:00Z"),
                ZoneId.of("America/Argentina/Buenos_Aires"))
        );

        // Aplicar las anotaciones transaccionales reales
        // del servicio mediante un proxy de Spring.

        var tx = new TransactionInterceptor();

        tx.setTransactionManager(s.transactionManager);

        tx.setTransactionAttributeSource(
            new AnnotationTransactionAttributeSource()
        );

        tx.afterPropertiesSet();

        var proxy = new ProxyFactory(real);

        proxy.setProxyTargetClass(true);

        proxy.addAdvice(tx);

        return (PartidoParticipanteDecisionService)
            proxy.getProxy();
    }

    private Fixture crearFixture(int cupos) {

        Fixture f = s.transactionTemplate.execute(t -> {

            List<?> ids =
                s.entityManager.createNativeQuery(
                    "SELECT id FROM users " +
                    "WHERE suspendido=0 AND role='USUARIO' " +
                    "ORDER BY id LIMIT 3"
                ).getResultList();

            assertEquals(3, ids.size());

            Long organizador =
                ((Number) ids.get(0)).longValue();

            Long jugador1 =
                ((Number) ids.get(1)).longValue();

            Long jugador2 =
                ((Number) ids.get(2)).longValue();

            Long ciudad =
                ((Number) s.entityManager.createNativeQuery(
                    "SELECT MIN(id) FROM ciudades"
                ).getSingleResult()).longValue();

            User uOrganizador =
                s.entityManager.getReference(
                    User.class, organizador
                );

            User uJugador1 =
                s.entityManager.getReference(
                    User.class, jugador1
                );

            User uJugador2 =
                s.entityManager.getReference(
                    User.class, jugador2
                );

            PartidoAbierto p = new PartidoAbierto();

            p.setOrganizador(uOrganizador);

            p.setCiudad(
                s.entityManager.getReference(
                    Ciudad.class, ciudad
                )
            );

            p.setTitulo(
                "TEST14E4F3-" + UUID.randomUUID()
            );

            p.setUbicacion("Fixture aislado");

            p.setModalidad(ModalidadPartido.FUTBOL_5);

            p.setFecha(LocalDate.of(2026, 12, 22));

            p.setHoraInicio(LocalTime.of(20, 0));

            p.setHoraFin(LocalTime.of(21, 0));

            p.setCuposTotales(cupos);

            p.setTipoInscripcion(
                TipoInscripcionPartido.APROBACION
            );

            p.setEstado(EstadoPartido.ABIERTO);

            p = s.partidos.saveAndFlush(p);

            Long idOrganizador = participante(
                p,
                uOrganizador,
                EstadoParticipante.ACEPTADO,
                PosicionJugador.CUALQUIERA
            );

            Long id1 = participante(
                p,
                uJugador1,
                EstadoParticipante.PENDIENTE,
                PosicionJugador.DEFENSOR
            );

            Long id2 = participante(
                p,
                uJugador2,
                EstadoParticipante.PENDIENTE,
                PosicionJugador.MEDIOCAMPISTA
            );

            PartidoEvento e = new PartidoEvento();

            e.setPartido(p);
            e.setActor(uOrganizador);

            e.setTipoEvento(
                TipoEventoPartido.PARTIDO_CREADO
            );

            e.setDetalle("Fixture rechazo JPA");

            s.eventos.saveAndFlush(e);

            // Fechas deterministas para verificar orden.
            // Dos solicitudes tienen exactamente la misma
            // fecha; el identificador desempata.

            assertEquals(
                3,
                s.entityManager.createNativeQuery(
                    "UPDATE partido_participantes " +
                    "SET created_at='2026-12-01 12:00:00', " +
                    "updated_at='2026-12-01 12:00:00' " +
                    "WHERE partido_id=:id"
                ).setParameter(
                    "id", p.getId()
                ).executeUpdate()
            );

            assertEquals(
                1,
                s.entityManager.createNativeQuery(
                    "UPDATE partido_participantes " +
                    "SET created_at='2026-12-01 11:00:00', " +
                    "updated_at='2026-12-01 11:00:00' " +
                    "WHERE id=:id"
                ).setParameter(
                    "id", idOrganizador
                ).executeUpdate()
            );

            assertEquals(1, s.entityManager.createNativeQuery(
                "UPDATE partidos_abiertos SET created_at='2026-12-01 10:00:00', " +
                "updated_at='2026-12-01 10:00:00' WHERE id=:id"
            ).setParameter("id", p.getId()).executeUpdate());

            return new Fixture(

                p.getId(),

                organizador,

                jugador1,

                jugador2,

                idOrganizador,

                id1,

                id2,

                uJugador1.getName(),

                p.getTitulo()
            );
        });

        assertNotNull(f);

        fixtures.add(f);

        return f;
    }

    private Long participante(

        PartidoAbierto partido,

        User usuario,

        EstadoParticipante estado,

        PosicionJugador posicion

    ) {

        PartidoParticipante p =
            new PartidoParticipante();

        p.setPartido(partido);

        p.setUsuario(usuario);

        p.setEstado(estado);

        p.setPosicionPreferida(posicion);

        return s.participantes
            .saveAndFlush(p)
            .getId();
    }

    private User identidad(Long id) {

        User usuario = new User();

        usuario.setId(id);

        return usuario;
    }

    // Obtener todas las columnas de las tres tablas
    // aisladas, sin registrar su contenido en consola.

    private Map<String, List<List<String>>> snapshot() {

        Map<String, List<List<String>>> resultado =
            new LinkedHashMap<>();

        try (
            Connection c = s.dataSource.getConnection();
            Statement st = c.createStatement()
        ) {

            for (String tabla : List.of(

                "partidos_abiertos",

                "partido_participantes",

                "partido_eventos"

            )) {

                List<List<String>> filas =
                    new ArrayList<>();

                try (
                    ResultSet rs = st.executeQuery(
                        "SELECT * FROM " + tabla +
                        " ORDER BY id"
                    )
                ) {

                    int columnas =
                        rs.getMetaData().getColumnCount();

                    while (rs.next()) {

                        List<String> fila =
                            new ArrayList<>();

                        for (int i = 1; i <= columnas; i++) {

                            fila.add(rs.getString(i));
                        }

                        filas.add(fila);
                    }
                }

                resultado.put(tabla, filas);
            }

        } catch (SQLException ex) {

            throw new IllegalStateException(
                "No se pudo obtener snapshot aislado.",
                ex
            );
        }

        return resultado;
    }

    private <T> T sinCambios(Supplier<T> operacion) {

        var antes = snapshot();

        try {

            return operacion.get();

        } finally {

            assertEquals(

                antes,

                snapshot(),

                "Una decision denegada no debe modificar registros."
            );
        }
    }

    private long version(Fixture f) {
        return s.transactionTemplate.execute(t ->
            s.partidos.findById(f.partidoId()).orElseThrow().getVersion());
    }

    private PartidoParticipanteGestionResponse rechazar(Fixture f, Long participante) {
        return servicio.rechazar(identidad(f.organizador()), f.partidoId(), participante);
    }

    private void denegar(HttpStatus status, Supplier<PartidoParticipanteGestionResponse> accion) {
        ApiException e = assertThrows(ApiException.class, () -> sinCambios(accion));
        assertEquals(status, e.getStatus());
    }

    private void verificarRechazo(Fixture f, Long participante, Long jugador,
            PosicionJugador posicion, EstadoPartido estado, long aceptados,
            long pendientes, int cupos) {
        long v = version(f);
        var antes = snapshot();
        var r = rechazar(f, participante);
        assertEquals(f.partidoId(), r.partidoId());
        assertEquals(participante, r.participanteId());
        assertEquals(jugador, r.usuarioId());
        assertEquals(EstadoParticipante.RECHAZADO, r.estado());
        assertEquals(posicion, r.posicionPreferida());
        assertEquals(estado, r.estadoPartido());
        assertEquals(cupos, r.cuposTotales());
        assertEquals(aceptados, r.jugadoresAceptados());
        assertEquals(pendientes, r.solicitudesPendientes());
        assertEquals(cupos - aceptados, r.cuposDisponibles());
        assertEquals(v + 1, r.version().longValue());
        s.transactionTemplate.executeWithoutResult(t -> {
            var p = s.partidos.findById(f.partidoId()).orElseThrow();
            var q = s.participantes.findById(participante).orElseThrow();
            assertEquals(estado, p.getEstado());
            assertEquals(v + 1, p.getVersion().longValue());
            assertEquals(cupos, ((Number)p.getCuposTotales()).intValue());
            assertEquals(f.organizador(), p.getOrganizador().getId());
            assertEquals(f.titulo(), p.getTitulo());
            assertEquals(TipoInscripcionPartido.APROBACION, p.getTipoInscripcion());
            assertEquals(LocalDateTime.of(2026,12,1,10,0), p.getCreatedAt());
            assertTrue(p.getUpdatedAt().isAfter(p.getCreatedAt()));
            assertEquals(EstadoParticipante.RECHAZADO, q.getEstado());
            assertEquals(jugador, q.getUsuario().getId());
            assertEquals(f.partidoId(), q.getPartido().getId());
            assertEquals(posicion, q.getPosicionPreferida());
            assertEquals(CREACION, q.getCreatedAt());
            assertTrue(q.getUpdatedAt().isAfter(CREACION));
            assertEquals(aceptados, s.participantes.countByPartido_IdAndEstado(f.partidoId(),EstadoParticipante.ACEPTADO));
            assertEquals(pendientes, s.participantes.countByPartido_IdAndEstado(f.partidoId(),EstadoParticipante.PENDIENTE));
            List<?> eventos = s.entityManager.createNativeQuery(
                "SELECT tipo_evento,actor_id,usuario_afectado_id,detalle,created_at " +
                "FROM partido_eventos WHERE partido_id=:id ORDER BY id DESC LIMIT 1"
            ).setParameter("id",f.partidoId()).getResultList();
            assertEquals(1,eventos.size());
            Object[] evento = (Object[]) eventos.get(0);
            assertEquals("PARTICIPANTE_RECHAZADO",evento[0].toString());
            assertEquals(f.organizador().longValue(),((Number)evento[1]).longValue());
            assertEquals(jugador.longValue(),((Number)evento[2]).longValue());
            assertEquals("Solicitud de inscripcion rechazada",evento[3]);
            assertNotNull(evento[4]);
        });
        var despues = snapshot();
        assertEquals(antes.get("partidos_abiertos").size(),despues.get("partidos_abiertos").size());
        assertEquals(antes.get("partido_participantes").size(),despues.get("partido_participantes").size());
        assertEquals(antes.get("partido_eventos").size()+1,despues.get("partido_eventos").size());
        assertEquals(antes.get("partido_eventos"),despues.get("partido_eventos").subList(0,antes.get("partido_eventos").size()));
        // Todos los participantes ajenos a la decision deben conservarse.
        var filasAntes = antes.get("partido_participantes");
        var filasDespues = despues.get("partido_participantes");
        int diferencias = 0;
        for (int i=0;i<filasAntes.size();i++) {
            if (!filasAntes.get(i).equals(filasDespues.get(i))) diferencias++;
        }
        assertEquals(1,diferencias);
    }

    @Test
    void rechazoAbiertoConservaCuposYRegistraUnEvento() {
        Fixture f = crearFixture(3);
        verificarRechazo(f,f.participante1(),f.jugador1(),PosicionJugador.DEFENSOR,EstadoPartido.ABIERTO,1,1,3);
    }

    @Test
    void rechazoEnCompletoConservaEstadoYJugadoresAceptados() {
        Fixture f = crearFixture(2);
        var a = servicio.aceptar(identidad(f.organizador()),f.partidoId(),f.participante1());
        assertEquals(EstadoPartido.COMPLETO,a.estadoPartido());
        verificarRechazo(f,f.participante2(),f.jugador2(),PosicionJugador.MEDIOCAMPISTA,EstadoPartido.COMPLETO,2,0,2);
    }

    @Test
    void dosRechazosIncrementanVersionSinConsumirCupos() {
        Fixture f = crearFixture(3);
        verificarRechazo(f,f.participante1(),f.jugador1(),PosicionJugador.DEFENSOR,EstadoPartido.ABIERTO,1,1,3);
        verificarRechazo(f,f.participante2(),f.jugador2(),PosicionJugador.MEDIOCAMPISTA,EstadoPartido.ABIERTO,1,0,3);
    }

    @Test
    void rechazoDuplicadoYPosteriorAceptacionNoModificanNada() {
        Fixture f = crearFixture(3);
        verificarRechazo(f,f.participante1(),f.jugador1(),PosicionJugador.DEFENSOR,EstadoPartido.ABIERTO,1,1,3);
        denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participante1()));
        denegar(HttpStatus.CONFLICT,()->servicio.aceptar(identidad(f.organizador()),f.partidoId(),f.participante1()));
    }

    @Test
    void noRechazaOrganizadorNiEstadosNoPendientes() {
        Fixture f = crearFixture(4);
        denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participanteOrganizador()));
        for (EstadoParticipante estado : List.of(EstadoParticipante.ACEPTADO,EstadoParticipante.RECHAZADO,
                EstadoParticipante.RETIRADO,EstadoParticipante.EXPULSADO)) {
            s.transactionTemplate.executeWithoutResult(t -> {
                var p = s.participantes.findById(f.participante1()).orElseThrow();
                p.setEstado(estado);
                s.participantes.saveAndFlush(p);
            });
            denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participante1()));
        }
    }

    @Test
    void soloOrganizadorAutenticadoPuedeRechazar() {
        Fixture f = crearFixture(3);
        denegar(HttpStatus.FORBIDDEN,()->servicio.rechazar(identidad(f.jugador1()),f.partidoId(),f.participante1()));
        denegar(HttpStatus.UNAUTHORIZED,()->servicio.rechazar(null,f.partidoId(),f.participante1()));
        denegar(HttpStatus.UNAUTHORIZED,()->servicio.rechazar(identidad(Long.MAX_VALUE),f.partidoId(),f.participante1()));
    }

    @Test
    void noRechazaParticipanteAjenoNiIdsInvalidosOInexistentes() {
        Fixture f = crearFixture(3);
        Fixture otro = crearFixture(3);
        denegar(HttpStatus.NOT_FOUND,()->rechazar(f,otro.participante1()));
        denegar(HttpStatus.NOT_FOUND,()->rechazar(f,Long.MAX_VALUE));
        denegar(HttpStatus.NOT_FOUND,()->servicio.rechazar(identidad(f.organizador()),Long.MAX_VALUE,f.participante1()));
        denegar(HttpStatus.BAD_REQUEST,()->rechazar(f,0L));
        denegar(HttpStatus.BAD_REQUEST,()->servicio.rechazar(identidad(f.organizador()),null,f.participante1()));
    }

    @Test
    void noRechazaEnInscripcionDirecta() {
        Fixture f = crearFixture(3);
        s.transactionTemplate.executeWithoutResult(t -> {
            var p = s.partidos.findById(f.partidoId()).orElseThrow();
            p.setTipoInscripcion(TipoInscripcionPartido.DIRECTA);
            s.partidos.saveAndFlush(p);
        });
        denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participante1()));
    }

    @Test
    void noRechazaConHorarioAlcanzado() {
        Fixture f = crearFixture(3);
        s.transactionTemplate.executeWithoutResult(t -> {
            var p = s.partidos.findById(f.partidoId()).orElseThrow();
            p.setFecha(LocalDate.of(2026,12,8));
            p.setHoraInicio(LocalTime.of(17,0));
            p.setHoraFin(LocalTime.of(18,0));
            s.partidos.saveAndFlush(p);
        });
        denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participante1()));
    }

    @Test
    void noRechazaEnEstadosTerminalesOEnCurso() {
        Fixture f = crearFixture(3);
        for (EstadoPartido estado : List.of(EstadoPartido.CANCELADO,EstadoPartido.FINALIZADO,EstadoPartido.EN_CURSO)) {
            s.transactionTemplate.executeWithoutResult(t -> {
                var p = s.partidos.findById(f.partidoId()).orElseThrow();
                p.setEstado(estado);
                s.partidos.saveAndFlush(p);
            });
            denegar(HttpStatus.CONFLICT,()->rechazar(f,f.participante1()));
        }
    }

    @Test
    void permiteResolverSolicitudDeJugadorSuspendido() {
        Fixture f = crearFixture(3);
        Long suspendido = s.transactionTemplate.execute(t -> {
            List<?> ids = s.entityManager.createNativeQuery(
                "SELECT id FROM users WHERE suspendido=1 ORDER BY id LIMIT 1").getResultList();
            assertEquals(1,ids.size());
            Long id = ((Number)ids.get(0)).longValue();
            assertEquals(1,s.entityManager.createNativeQuery(
                "UPDATE partido_participantes SET usuario_id=:usuario WHERE id=:id")
                .setParameter("usuario",id).setParameter("id",f.participante1()).executeUpdate());
            return id;
        });
        verificarRechazo(f,f.participante1(),suspendido,PosicionJugador.DEFENSOR,EstadoPartido.ABIERTO,1,1,3);
    }

    @Test
    void rechazoNoModificaOtroPartidoNiSuHistorial() {
        Fixture f = crearFixture(3);
        Fixture otro = crearFixture(3);
        var antes = snapshot();
        verificarRechazo(f,f.participante1(),f.jugador1(),PosicionJugador.DEFENSOR,EstadoPartido.ABIERTO,1,1,3);
        var despues = snapshot();
        assertEquals(antes.get("partidos_abiertos").get(1),despues.get("partidos_abiertos").get(1));
        assertEquals(antes.get("partido_participantes").subList(3,6),despues.get("partido_participantes").subList(3,6));
        assertEquals(antes.get("partido_eventos").get(1),despues.get("partido_eventos").get(1));
    }
}
