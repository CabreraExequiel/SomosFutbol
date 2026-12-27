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

import java.sql.Connection;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.*;
import java.util.*;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoParticipanteDecisionRollback14C2E4F4Test {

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


        servicio = crearServicio(s.partidos, s.participantes, s.eventos);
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
        PartidoAbiertoRepository partidos,
        PartidoParticipanteRepository participantes,
        PartidoEventoRepository eventos
    ) {

        var factory =
            new JpaRepositoryFactory(s.entityManager);

        var real = new PartidoParticipanteDecisionService(

            partidos,

            participantes,
            eventos,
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
                "TEST14E4F4-" + UUID.randomUUID()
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

            e.setDetalle("Fixture rollback JPA");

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

    private enum Punto { PARTICIPANTE, PARTIDO, EVENTO_1, EVENTO_2 }

    private static final class FalloInyectado extends RuntimeException {
        FalloInyectado(Punto punto) { super("Rollback controlado: " + punto); }
    }

    // Delegar TODAS las operaciones al repositorio real. Fallar solamente
    // despues del saveAndFlush seleccionado, nunca antes de la escritura.
    private <T> T despuesDeFlush(Class<T> tipo, T real, int numero, Runnable comprobar) {
        AtomicInteger llamadas = new AtomicInteger();
        return tipo.cast(Proxy.newProxyInstance(tipo.getClassLoader(),
            new Class<?>[]{tipo}, (proxy, metodo, args) -> {
                Object resultado;
                try {
                    resultado = metodo.invoke(real, args);
                } catch (InvocationTargetException ex) {
                    throw ex.getCause();
                }
                if (metodo.getName().equals("saveAndFlush")
                        && llamadas.incrementAndGet() == numero) {
                    comprobar.run();
                }
                return resultado;
            }));
    }

    private Object valor(String sql, Long id) {
        return s.entityManager.createNativeQuery(sql)
            .setParameter("id", id).getSingleResult();
    }

    private long numero(String sql, Long id) {
        return ((Number) valor(sql, id)).longValue();
    }

    private void verificarRollback(boolean aceptar, int cupos, boolean yaCompleto,
                                   Punto punto) {
        Fixture f = crearFixture(cupos);
        // Para rechazo en COMPLETO, preparar un llenado real y confirmado.
        Long objetivo = f.participante1();
        if (yaCompleto) {
            var r = servicio.aceptar(identidad(f.organizador()), f.partidoId(), objetivo);
            assertEquals(EstadoPartido.COMPLETO, r.estadoPartido());
            objetivo = f.participante2();
        }
        final Long id = objetivo;
        final String estadoOriginal = yaCompleto ? "COMPLETO" : "ABIERTO";
        final String estadoFinal = aceptar && cupos == 2 ? "COMPLETO" : estadoOriginal;
        final String estadoParticipante = aceptar ? "ACEPTADO" : "RECHAZADO";
        final long version = s.transactionTemplate.execute(t ->
            s.partidos.findById(f.partidoId()).orElseThrow().getVersion());
        var antes = snapshot();
        final long eventosAntes = antes.get("partido_eventos").size();
        final long aceptadosAntes = yaCompleto ? 2 : 1;
        final long pendientesAntes = yaCompleto ? 1 : 2;
        final FalloInyectado fallo = new FalloInyectado(punto);
        AtomicInteger alcanzado = new AtomicInteger();

        Runnable comprobar = () -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            assertFalse(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
            assertEquals(Integer.valueOf(TransactionDefinition.ISOLATION_READ_COMMITTED),
                TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
            // Consultas nativas en la MISMA transaccion: prueban que el
            // UPDATE/INSERT realmente llego a MariaDB antes del fallo.
            assertEquals(estadoParticipante, valor(
                "SELECT estado FROM partido_participantes WHERE id=:id", id).toString());
            assertEquals(aceptadosAntes + (aceptar ? 1 : 0), numero(
                "SELECT COUNT(*) FROM partido_participantes WHERE partido_id=:id AND estado='ACEPTADO'", f.partidoId()));
            assertEquals(pendientesAntes - 1, numero(
                "SELECT COUNT(*) FROM partido_participantes WHERE partido_id=:id AND estado='PENDIENTE'", f.partidoId()));
            boolean partidoEscrito = punto != Punto.PARTICIPANTE;
            assertEquals(partidoEscrito ? version + 1 : version, numero(
                "SELECT version FROM partidos_abiertos WHERE id=:id", f.partidoId()));
            assertEquals(partidoEscrito ? estadoFinal : estadoOriginal, valor(
                "SELECT estado FROM partidos_abiertos WHERE id=:id", f.partidoId()).toString());
            int nuevos = punto == Punto.EVENTO_2 ? 2 : punto == Punto.EVENTO_1 ? 1 : 0;
            assertEquals(eventosAntes + nuevos, numero(
                "SELECT COUNT(*) FROM partido_eventos WHERE partido_id=:id", f.partidoId()));
            if (nuevos > 0) {
                String esperado = punto == Punto.EVENTO_2 ? "PARTIDO_COMPLETO" :
                    aceptar ? "PARTICIPANTE_ACEPTADO" : "PARTICIPANTE_RECHAZADO";
                assertEquals(esperado, valor("SELECT tipo_evento FROM partido_eventos " +
                    "WHERE partido_id=:id ORDER BY id DESC LIMIT 1", f.partidoId()).toString());
            }
            alcanzado.incrementAndGet();
            throw fallo;
        };

        var partidos = punto == Punto.PARTIDO
            ? despuesDeFlush(PartidoAbiertoRepository.class, s.partidos, 1, comprobar) : s.partidos;
        var participantes = punto == Punto.PARTICIPANTE
            ? despuesDeFlush(PartidoParticipanteRepository.class, s.participantes, 1, comprobar) : s.participantes;
        var eventos = (punto == Punto.EVENTO_1 || punto == Punto.EVENTO_2)
            ? despuesDeFlush(PartidoEventoRepository.class, s.eventos,
                punto == Punto.EVENTO_2 ? 2 : 1, comprobar) : s.eventos;
        var conFallo = crearServicio(partidos, participantes, eventos);
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        var ex = assertThrows(FalloInyectado.class, () -> {
            if (aceptar) conFallo.aceptar(identidad(f.organizador()), f.partidoId(), id);
            else conFallo.rechazar(identidad(f.organizador()), f.partidoId(), id);
        });
        assertSame(fallo, ex);
        assertEquals(1, alcanzado.get());
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        // Conexion independiente, despues del rollback: todas las columnas
        // deben coincidir (incluidas version, fechas y eventos originales).
        assertEquals(antes, snapshot(), "Rollback incompleto");

        // Reintentar la misma decision sin inyeccion: debe confirmar una sola
        // vez, sin duplicar eventos ni perder cupos/versiones.
        PartidoParticipanteGestionResponse r = aceptar
            ? servicio.aceptar(identidad(f.organizador()), f.partidoId(), id)
            : servicio.rechazar(identidad(f.organizador()), f.partidoId(), id);
        assertEquals(EstadoParticipante.valueOf(estadoParticipante), r.estado());
        assertEquals(EstadoPartido.valueOf(estadoFinal), r.estadoPartido());
        assertEquals(version + 1, r.version().longValue());
        assertEquals(aceptadosAntes + (aceptar ? 1 : 0), r.jugadoresAceptados());
        assertEquals(pendientesAntes - 1, r.solicitudesPendientes());
        assertEquals(cupos - r.jugadoresAceptados(), r.cuposDisponibles());
        long eventosNuevos = aceptar && cupos == 2 ? 2 : 1;
        s.transactionTemplate.executeWithoutResult(t -> {
            assertEquals(estadoParticipante, valor(
                "SELECT estado FROM partido_participantes WHERE id=:id", id).toString());
            assertEquals(estadoFinal, valor(
                "SELECT estado FROM partidos_abiertos WHERE id=:id", f.partidoId()).toString());
            assertEquals(version + 1, numero(
                "SELECT version FROM partidos_abiertos WHERE id=:id", f.partidoId()));
            assertEquals(eventosAntes + eventosNuevos, numero(
                "SELECT COUNT(*) FROM partido_eventos WHERE partido_id=:id", f.partidoId()));
        });
        var despues = snapshot();
        assertEquals(antes.get("partidos_abiertos").size(), despues.get("partidos_abiertos").size());
        assertEquals(antes.get("partido_participantes").size(), despues.get("partido_participantes").size());
        assertEquals(antes.get("partido_eventos"),
            despues.get("partido_eventos").subList(0, (int) eventosAntes));
    }

    @Test
    void aceptarRollbackTrasGuardarParticipante() {
        verificarRollback(true, 3, false, Punto.PARTICIPANTE);
    }
    @Test
    void aceptarRollbackTrasCompletarPartido() {
        verificarRollback(true, 2, false, Punto.PARTIDO);
    }
    @Test
    void aceptarRollbackTrasPrimerEvento() {
        verificarRollback(true, 3, false, Punto.EVENTO_1);
    }
    @Test
    void aceptarRollbackTrasSegundoEventoUltimoCupo() {
        verificarRollback(true, 2, false, Punto.EVENTO_2);
    }
    @Test
    void rechazarRollbackTrasGuardarParticipante() {
        verificarRollback(false, 3, false, Punto.PARTICIPANTE);
    }
    @Test
    void rechazarRollbackTrasActualizarVersion() {
        verificarRollback(false, 3, false, Punto.PARTIDO);
    }
    @Test
    void rechazarRollbackTrasEventoEnAbierto() {
        verificarRollback(false, 3, false, Punto.EVENTO_1);
    }
    @Test
    void rechazarRollbackTrasEventoEnCompleto() {
        verificarRollback(false, 2, true, Punto.EVENTO_1);
    }
}
