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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.*;
import java.util.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.AdditionalAnswers.delegatesTo;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoParticipanteConsultaPersistencia14C2E4F1Test {

    private static PartidoJpaTestSupport14B1 s;

    private PartidoParticipanteGestionService servicio;

    private final List<Fixture> fixtures =
        new ArrayList<>();

    private Fixture principal;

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

        principal = crearFixture();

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

    private PartidoParticipanteGestionService crearServicio(
        PartidoAbiertoRepository partidos
    ) {

        var factory =
            new JpaRepositoryFactory(s.entityManager);

        var real = new PartidoParticipanteGestionService(

            partidos,

            s.participantes,

            factory.getRepository(UserRepository.class)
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

        return (PartidoParticipanteGestionService)
            proxy.getProxy();
    }

    private Fixture crearFixture() {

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
                "TEST14E4F1-" + UUID.randomUUID()
            );

            p.setUbicacion("Fixture aislado");

            p.setModalidad(ModalidadPartido.FUTBOL_5);

            p.setFecha(LocalDate.of(2026, 12, 22));

            p.setHoraInicio(LocalTime.of(20, 0));

            p.setHoraFin(LocalTime.of(21, 0));

            p.setCuposTotales(2);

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

            e.setDetalle("Fixture consulta JPA");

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

                "La consulta no debe modificar registros."
            );
        }
    }

    private PartidoParticipantePaginaResponse consultar(

        Fixture f,

        EstadoParticipante estado,

        int pagina,

        int tamanio

    ) {

        return sinCambios(() -> servicio.listar(

            identidad(f.organizador()),

            f.partidoId(),

            estado,

            pagina,

            tamanio
        ));
    }

    private List<Long> ids(
        PartidoParticipantePaginaResponse respuesta
    ) {

        return respuesta.contenido().stream()
            .map(
                PartidoParticipanteListadoResponse::participanteId
            ).toList();
    }

    private void contadores(
        PartidoParticipantePaginaResponse r
    ) {

        assertEquals(2, r.cuposTotales());

        assertEquals(1L, r.jugadoresAceptados());

        assertEquals(2L, r.solicitudesPendientes());

        assertEquals(1L, r.cuposDisponibles());
    }

    // 1
    @Test
    void consultaRealConIdentidadesYFechas() {

        var r = consultar(
            principal, null, 0, 20
        );

        assertEquals(
            principal.partidoId(),
            r.partidoId()
        );

        assertEquals(0L, r.version().longValue());

        assertEquals(
            EstadoPartido.ABIERTO,
            r.estadoPartido()
        );

        assertEquals(
            TipoInscripcionPartido.APROBACION,
            r.tipoInscripcion()
        );

        contadores(r);

        assertEquals(
            List.of(
                principal.participanteOrganizador(),
                principal.participante1(),
                principal.participante2()
            ),
            ids(r)
        );

        assertEquals(3L, r.totalElementos());

        assertEquals(1, r.totalPaginas());

        assertTrue(r.primera());

        assertTrue(r.ultima());

        var organizador = r.contenido().get(0);

        assertTrue(organizador.organizador());

        assertEquals(
            principal.organizador(),
            organizador.usuarioId()
        );

        assertEquals(
            CREACION.minusHours(1),
            organizador.createdAt()
        );

        var jugador = r.contenido().get(1);

        assertFalse(jugador.organizador());

        assertEquals(
            principal.jugador1(),
            jugador.usuarioId()
        );

        assertEquals(
            principal.nombreJugador1(),
            jugador.nombre()
        );

        assertEquals(
            EstadoParticipante.PENDIENTE,
            jugador.estado()
        );

        assertEquals(
            PosicionJugador.DEFENSOR,
            jugador.posicionPreferida()
        );

        assertEquals(
            CREACION,
            jugador.createdAt()
        );

        assertEquals(
            CREACION,
            jugador.updatedAt()
        );
    }

    // 2
    @Test
    void filtrosRealesConContadoresGlobales() {

        var pendientes = consultar(
            principal,
            EstadoParticipante.PENDIENTE,
            0, 20
        );

        assertEquals(
            List.of(
                principal.participante1(),
                principal.participante2()
            ),
            ids(pendientes)
        );

        assertEquals(2L, pendientes.totalElementos());

        contadores(pendientes);

        var aceptados = consultar(
            principal,
            EstadoParticipante.ACEPTADO,
            0, 20
        );

        assertEquals(
            List.of(
                principal.participanteOrganizador()
            ),
            ids(aceptados)
        );

        assertEquals(1L, aceptados.totalElementos());

        contadores(aceptados);
    }

    // 3
    @Test
    void paginacionRealConOrdenEstable() {

        var primera = consultar(
            principal, null, 0, 2
        );

        assertEquals(
            List.of(
                principal.participanteOrganizador(),
                principal.participante1()
            ),
            ids(primera)
        );

        assertEquals(3L, primera.totalElementos());

        assertEquals(2, primera.totalPaginas());

        assertEquals(0, primera.pagina());

        assertEquals(2, primera.tamanio());

        assertTrue(primera.primera());

        assertFalse(primera.ultima());

        var segunda = consultar(
            principal, null, 1, 2
        );

        assertEquals(
            List.of(principal.participante2()),
            ids(segunda)
        );

        assertEquals(3L, segunda.totalElementos());

        assertEquals(2, segunda.totalPaginas());

        assertFalse(segunda.primera());

        assertTrue(segunda.ultima());

        var vacia = consultar(
            principal, null, 5, 2
        );

        assertTrue(vacia.contenido().isEmpty());

        assertEquals(3L, vacia.totalElementos());

        assertEquals(2, vacia.totalPaginas());

        contadores(primera);
        contadores(segunda);
        contadores(vacia);
    }

    // 4
    @Test
    void consultaEstadosHistoricosDeParticipacion() {

        for (EstadoParticipante estado : List.of(

            EstadoParticipante.RECHAZADO,

            EstadoParticipante.RETIRADO,

            EstadoParticipante.EXPULSADO

        )) {

            // Preparar el fixture en la base aislada.
            // No constituye una decision del organizador.

            s.transactionTemplate.executeWithoutResult(t -> {

                var participante =
                    s.participantes.findById(
                        principal.participante1()
                    ).orElseThrow();

                participante.setEstado(estado);

                s.participantes.saveAndFlush(participante);
            });

            var r = consultar(
                principal, estado, 0, 20
            );

            assertEquals(
                List.of(principal.participante1()),
                ids(r)
            );

            assertEquals(
                estado,
                r.contenido().get(0).estado()
            );

            assertEquals(1L, r.totalElementos());

            assertEquals(1L, r.jugadoresAceptados());

            assertEquals(1L, r.solicitudesPendientes());

            assertEquals(1L, r.cuposDisponibles());

            assertEquals(0L, r.version().longValue());
        }

        var rechazados = consultar(

            principal,

            EstadoParticipante.RECHAZADO,

            0, 20
        );

        assertTrue(rechazados.contenido().isEmpty());

        assertEquals(0L, rechazados.totalElementos());
    }

    // 5
    @Test
    void noMezclaParticipantesDeOtrosPartidos() {

        Fixture otro = crearFixture();

        assertNotEquals(
            principal.partidoId(),
            otro.partidoId()
        );

        var r = consultar(
            principal, null, 0, 20
        );

        assertEquals(
            List.of(

                principal.participanteOrganizador(),

                principal.participante1(),

                principal.participante2()
            ),
            ids(r)
        );

        assertFalse(
            ids(r).contains(otro.participante1())
        );

        assertFalse(
            ids(r).contains(otro.participante2())
        );

        var rOtro = consultar(
            otro, null, 0, 20
        );

        assertEquals(
            List.of(

                otro.participanteOrganizador(),

                otro.participante1(),

                otro.participante2()
            ),
            ids(rOtro)
        );

        contadores(r);

        contadores(rOtro);
    }

    // 6
    @Test
    void autorizacionRealYPartidoInexistente() {

        ApiException ajeno = assertThrows(

            ApiException.class,

            () -> sinCambios(() -> servicio.listar(

                identidad(principal.jugador1()),

                principal.partidoId(),

                null, 0, 20
            ))
        );

        assertEquals(
            HttpStatus.FORBIDDEN,
            ajeno.getStatus()
        );

        ApiException inexistente = assertThrows(

            ApiException.class,

            () -> sinCambios(() -> servicio.listar(

                identidad(principal.organizador()),

                Long.MAX_VALUE,

                null, 0, 20
            ))
        );

        assertEquals(
            HttpStatus.NOT_FOUND,
            inexistente.getStatus()
        );

        ApiException sinSesion = assertThrows(

            ApiException.class,

            () -> sinCambios(() -> servicio.listar(

                null,

                principal.partidoId(),

                null, 0, 20
            ))
        );

        assertEquals(
            HttpStatus.UNAUTHORIZED,
            sinSesion.getStatus()
        );
    }

    // 7
    @Test
    void consultaHistoricoCanceladoConservaHistorial() {

        s.transactionTemplate.executeWithoutResult(t -> {

            assertEquals(

                1,

                s.entityManager.createNativeQuery(
                    "UPDATE partidos_abiertos " +
                    "SET estado='CANCELADO', " +
                    "fecha='2020-01-01' " +
                    "WHERE id=:id"
                ).setParameter(
                    "id", principal.partidoId()
                ).executeUpdate()
            );
        });

        var r = consultar(
            principal, null, 0, 20
        );

        assertEquals(

            EstadoPartido.CANCELADO,

            r.estadoPartido()
        );

        assertEquals(3L, r.totalElementos());

        assertEquals(0L, r.version().longValue());

        contadores(r);
    }

    // 8
    @Test
    void transaccionRealSoloLecturaRepeatableRead() {

        // Decorar el repositorio sin sustituir sus
        // operaciones reales sobre MariaDB.

        PartidoAbiertoRepository observado = mock(

            PartidoAbiertoRepository.class,

            delegatesTo(s.partidos)
        );

        doAnswer(invocacion -> {

            assertTrue(

                TransactionSynchronizationManager
                    .isActualTransactionActive()
            );

            assertTrue(

                TransactionSynchronizationManager
                    .isCurrentTransactionReadOnly()
            );

            assertEquals(

                Integer.valueOf(
                    TransactionDefinition.ISOLATION_REPEATABLE_READ
                ),

                TransactionSynchronizationManager
                    .getCurrentTransactionIsolationLevel()
            );

            Object aislamiento =
                s.entityManager.createNativeQuery(
                    "SELECT @@tx_isolation"
                ).getSingleResult();

            assertEquals(

                "REPEATABLE-READ",

                String.valueOf(aislamiento)
                    .toUpperCase(Locale.ROOT)
            );

            Long id = invocacion.getArgument(0);

            return s.partidos.findById(id);

        }).when(observado).findById(
            principal.partidoId()
        );

        servicio = crearServicio(observado);

        var r = consultar(
            principal, null, 0, 20
        );

        assertEquals(3L, r.totalElementos());

        contadores(r);

        verify(observado).findById(
            principal.partidoId()
        );

        assertFalse(

            TransactionSynchronizationManager
                .isActualTransactionActive()
        );
    }
}
