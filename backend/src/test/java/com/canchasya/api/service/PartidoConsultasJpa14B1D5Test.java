package com.canchasya.api.service;

import com.canchasya.api.model.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoConsultasJpa14B1D5Test {

    private static PartidoJpaTestSupport14B1 soporte;

    private static final LocalDate FECHA_BASE =
        LocalDate.of(2099, 8, 15);

    private static final List<EstadoPartido> VISIBLES =
        List.of(
            EstadoPartido.ABIERTO,
            EstadoPartido.COMPLETO
        );

    @BeforeAll
    static void iniciar() throws Exception {

        soporte = new PartidoJpaTestSupport14B1();

        verificarTablasVacias();
    }

    @AfterAll
    static void cerrar() {

        if (soporte != null) {

            try {
                verificarTablasVacias();
            } finally {
                soporte.close();
            }
        }
    }

    private static void verificarTablasVacias() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                assertEquals(
                    0L,
                    soporte.partidos.count()
                );

                assertEquals(
                    0L,
                    soporte.participantes.count()
                );

                assertEquals(
                    0L,
                    soporte.eventos.count()
                );
            }
        );
    }

    private void enRollback(Runnable prueba) {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {
                    prueba.run();
                } finally {
                    status.setRollbackOnly();
                }
            }
        );

        verificarTablasVacias();
    }

    private Long referenciaId(
        String tabla,
        int indice
    ) {

        if (!tabla.equals("users") &&
            !tabla.equals("ciudades")) {

            throw new IllegalArgumentException(
                "Tabla de referencia no autorizada."
            );
        }

        List<?> ids =
            soporte.entityManager.createNativeQuery(
                "SELECT id FROM " + tabla + " ORDER BY id"
            )
            .setMaxResults(10)
            .getResultList();

        assertTrue(
            ids.size() > indice,
            "Datos de referencia insuficientes."
        );

        return ((Number) ids.get(indice)).longValue();
    }

    private PartidoAbierto crearPartido(
        int organizador,
        int ciudad,
        ModalidadPartido modalidad,
        EstadoPartido estado,
        LocalDate fecha,
        int hora
    ) {

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setOrganizador(
            soporte.entityManager.getReference(
                User.class,
                referenciaId("users", organizador)
            )
        );

        partido.setCiudad(
            soporte.entityManager.getReference(
                Ciudad.class,
                referenciaId("ciudades", ciudad)
            )
        );

        partido.setTitulo(
            "TEST14D5-" + UUID.randomUUID()
        );

        partido.setModalidad(modalidad);
        partido.setEstado(estado);
        partido.setFecha(fecha);

        partido.setHoraInicio(
            LocalTime.of(hora, 0)
        );

        partido.setHoraFin(
            LocalTime.of(hora + 1, 0)
        );

        partido.setUbicacion(
            "Ubicacion sintetica TEST14D5"
        );

        partido.setCuposTotales(
            modalidad.getCuposMaximos()
        );

        return soporte.partidos.saveAndFlush(partido);
    }

    private PartidoParticipante crearParticipante(
        PartidoAbierto partido,
        int usuario,
        EstadoParticipante estado
    ) {

        PartidoParticipante participante =
            new PartidoParticipante();

        participante.setPartido(partido);

        participante.setUsuario(
            soporte.entityManager.getReference(
                User.class,
                referenciaId("users", usuario)
            )
        );

        participante.setEstado(estado);

        return soporte.participantes
            .saveAndFlush(participante);
    }

    private Page<PartidoAbierto> buscar(
        LocalDate desde,
        Long ciudadId,
        ModalidadPartido modalidad,
        int pagina,
        int tamanio
    ) {

        soporte.entityManager.clear();

        return soporte.partidos.buscarPartidos(
            VISIBLES,
            desde,
            ciudadId,
            modalidad,
            PageRequest.of(pagina, tamanio)
        );
    }

    private List<Long> ids(
        Page<PartidoAbierto> pagina
    ) {

        return pagina.getContent()
            .stream()
            .map(PartidoAbierto::getId)
            .toList();
    }

    private void crearConjunto() {

        crearPartido(
            0, 0,
            ModalidadPartido.FUTBOL_5,
            EstadoPartido.ABIERTO,
            FECHA_BASE, 18
        );

        crearPartido(
            0, 1,
            ModalidadPartido.FUTBOL_7,
            EstadoPartido.COMPLETO,
            FECHA_BASE, 19
        );

        crearPartido(
            1, 0,
            ModalidadPartido.FUTBOL_5,
            EstadoPartido.CANCELADO,
            FECHA_BASE, 20
        );

        crearPartido(
            1, 0,
            ModalidadPartido.FUTBOL_11,
            EstadoPartido.ABIERTO,
            FECHA_BASE.plusDays(1), 18
        );

        crearPartido(
            0, 0,
            ModalidadPartido.FUTBOL_5,
            EstadoPartido.ABIERTO,
            FECHA_BASE.minusDays(1), 17
        );

        crearPartido(
            1, 1,
            ModalidadPartido.FUTBOL_7,
            EstadoPartido.FINALIZADO,
            FECHA_BASE, 16
        );

        crearPartido(
            1, 1,
            ModalidadPartido.FUTBOL_9,
            EstadoPartido.EN_CURSO,
            FECHA_BASE, 17
        );
    }

    @Test
    void devuelveAbiertosYCompletos() {

        enRollback(() -> {

            crearConjunto();

            var resultado = buscar(
                FECHA_BASE,
                null,
                null,
                0, 20
            );

            assertEquals(
                3L,
                resultado.getTotalElements()
            );

            assertTrue(
                resultado.getContent()
                    .stream()
                    .allMatch(
                        p -> VISIBLES.contains(
                            p.getEstado()
                        )
                    )
            );
        });
    }

    @Test
    void filtraPorCiudad() {

        enRollback(() -> {

            crearConjunto();

            Long ciudadId =
                referenciaId("ciudades", 0);

            var resultado = buscar(
                FECHA_BASE,
                ciudadId,
                null,
                0, 20
            );

            assertEquals(
                2L,
                resultado.getTotalElements()
            );

            assertTrue(
                resultado.getContent()
                    .stream()
                    .allMatch(
                        p -> ciudadId.equals(
                            p.getCiudad().getId()
                        )
                    )
            );
        });
    }

    @Test
    void filtraPorModalidad() {

        enRollback(() -> {

            crearConjunto();

            var resultado = buscar(
                FECHA_BASE,
                null,
                ModalidadPartido.FUTBOL_7,
                0, 20
            );

            assertEquals(
                1L,
                resultado.getTotalElements()
            );

            assertEquals(
                ModalidadPartido.FUTBOL_7,
                resultado.getContent()
                    .get(0)
                    .getModalidad()
            );

            assertEquals(
                EstadoPartido.COMPLETO,
                resultado.getContent()
                    .get(0)
                    .getEstado()
            );
        });
    }

    @Test
    void filtraPorFechaMinimaInclusiva() {

        enRollback(() -> {

            crearConjunto();

            assertEquals(
                4L,
                buscar(
                    FECHA_BASE.minusDays(1),
                    null, null, 0, 20
                ).getTotalElements()
            );

            assertEquals(
                3L,
                buscar(
                    FECHA_BASE,
                    null, null, 0, 20
                ).getTotalElements()
            );

            var resultado = buscar(
                FECHA_BASE.plusDays(1),
                null, null, 0, 20
            );

            assertEquals(
                1L,
                resultado.getTotalElements()
            );

            assertEquals(
                FECHA_BASE.plusDays(1),
                resultado.getContent()
                    .get(0)
                    .getFecha()
            );
        });
    }

    @Test
    void combinaFiltros() {

        enRollback(() -> {

            crearConjunto();

            Long ciudadId =
                referenciaId("ciudades", 0);

            var resultado = buscar(
                FECHA_BASE,
                ciudadId,
                ModalidadPartido.FUTBOL_5,
                0, 20
            );

            assertEquals(
                1L,
                resultado.getTotalElements()
            );

            PartidoAbierto partido =
                resultado.getContent().get(0);

            assertEquals(
                ciudadId,
                partido.getCiudad().getId()
            );

            assertEquals(
                EstadoPartido.ABIERTO,
                partido.getEstado()
            );

            assertEquals(
                ModalidadPartido.FUTBOL_5,
                partido.getModalidad()
            );

            assertEquals(
                FECHA_BASE,
                partido.getFecha()
            );
        });
    }

    @Test
    void devuelvePaginaVaciaSinCoincidencias() {

        enRollback(() -> {

            crearConjunto();

            var resultado = buscar(
                FECHA_BASE,
                null,
                ModalidadPartido.FUTBOL_8,
                0, 10
            );

            assertTrue(resultado.isEmpty());

            assertEquals(
                0L,
                resultado.getTotalElements()
            );

            assertEquals(
                0,
                resultado.getTotalPages()
            );
        });
    }

    @Test
    void paginaSinDuplicadosNiOmisiones() {

        enRollback(() -> {

            List<Long> esperados =
                new ArrayList<>();

            for (int i = 0; i < 5; i++) {

                PartidoAbierto partido =
                    crearPartido(
                        0, 0,
                        ModalidadPartido.FUTBOL_5,
                        EstadoPartido.ABIERTO,
                        FECHA_BASE,
                        15 + i
                    );

                esperados.add(partido.getId());
            }

            var pagina0 = buscar(
                FECHA_BASE,
                null, null, 0, 2
            );

            var pagina1 = buscar(
                FECHA_BASE,
                null, null, 1, 2
            );

            var pagina2 = buscar(
                FECHA_BASE,
                null, null, 2, 2
            );

            var pagina3 = buscar(
                FECHA_BASE,
                null, null, 3, 2
            );

            assertEquals(
                5L,
                pagina0.getTotalElements()
            );

            assertEquals(
                3,
                pagina0.getTotalPages()
            );

            assertEquals(
                2,
                pagina0.getNumberOfElements()
            );

            assertEquals(
                2,
                pagina1.getNumberOfElements()
            );

            assertEquals(
                1,
                pagina2.getNumberOfElements()
            );

            assertTrue(pagina3.isEmpty());

            List<Long> obtenidos =
                new ArrayList<>();

            obtenidos.addAll(ids(pagina0));
            obtenidos.addAll(ids(pagina1));
            obtenidos.addAll(ids(pagina2));

            assertEquals(
                esperados,
                obtenidos
            );

            assertEquals(
                5,
                new HashSet<>(obtenidos).size()
            );
        });
    }

    @Test
    void ordenaPorFechaHoraEId() {

        enRollback(() -> {

            Long ultimo = crearPartido(
                0, 0,
                ModalidadPartido.FUTBOL_5,
                EstadoPartido.ABIERTO,
                FECHA_BASE.plusDays(1), 18
            ).getId();

            Long tercero = crearPartido(
                0, 0,
                ModalidadPartido.FUTBOL_5,
                EstadoPartido.ABIERTO,
                FECHA_BASE, 20
            ).getId();

            Long primero = crearPartido(
                0, 0,
                ModalidadPartido.FUTBOL_5,
                EstadoPartido.ABIERTO,
                FECHA_BASE, 18
            ).getId();

            Long segundo = crearPartido(
                0, 0,
                ModalidadPartido.FUTBOL_5,
                EstadoPartido.ABIERTO,
                FECHA_BASE, 18
            ).getId();

            var resultado = buscar(
                FECHA_BASE,
                null, null, 0, 20
            );

            assertEquals(
                List.of(
                    primero,
                    segundo,
                    tercero,
                    ultimo
                ),
                ids(resultado)
            );
        });
    }

    @Test
    void consultaPartidosDelOrganizador() {

        enRollback(() -> {

            crearConjunto();

            Long organizadorId =
                referenciaId("users", 0);

            soporte.entityManager.clear();

            var resultado =
                soporte.partidos
                    .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                        organizadorId,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                3L,
                resultado.getTotalElements()
            );

            assertTrue(
                resultado.getContent()
                    .stream()
                    .allMatch(
                        p -> organizadorId.equals(
                            p.getOrganizador().getId()
                        )
                    )
            );

            assertEquals(
                LocalTime.of(19, 0),
                resultado.getContent()
                    .get(0)
                    .getHoraInicio()
            );

            assertEquals(
                FECHA_BASE.minusDays(1),
                resultado.getContent()
                    .get(2)
                    .getFecha()
            );
        });
    }

    @Test
    void consultaSolamenteParticipantesAceptados() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido(
                    0, 0,
                    ModalidadPartido.FUTBOL_5,
                    EstadoPartido.ABIERTO,
                    FECHA_BASE, 18
                );

            Long partidoId = partido.getId();

            Long primero = crearParticipante(
                partido, 1,
                EstadoParticipante.ACEPTADO
            ).getId();

            crearParticipante(
                partido, 2,
                EstadoParticipante.PENDIENTE
            );

            Long segundo = crearParticipante(
                partido, 3,
                EstadoParticipante.ACEPTADO
            ).getId();

            crearParticipante(
                partido, 4,
                EstadoParticipante.RETIRADO
            );

            soporte.entityManager.clear();

            var resultado =
                soporte.participantes
                    .findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                        partidoId,
                        EstadoParticipante.ACEPTADO,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                List.of(primero, segundo),
                resultado.stream()
                    .map(PartidoParticipante::getId)
                    .toList()
            );
        });
    }

    @Test
    void consultaInscripcionesDelUsuario() {

        enRollback(() -> {

            PartidoAbierto partido1 =
                crearPartido(
                    0, 0,
                    ModalidadPartido.FUTBOL_5,
                    EstadoPartido.ABIERTO,
                    FECHA_BASE, 18
                );

            PartidoAbierto partido2 =
                crearPartido(
                    0, 1,
                    ModalidadPartido.FUTBOL_7,
                    EstadoPartido.ABIERTO,
                    FECHA_BASE, 19
                );

            Long primero = crearParticipante(
                partido1, 1,
                EstadoParticipante.PENDIENTE
            ).getId();

            Long segundo = crearParticipante(
                partido2, 1,
                EstadoParticipante.ACEPTADO
            ).getId();

            crearParticipante(
                partido1, 2,
                EstadoParticipante.ACEPTADO
            );

            Long usuarioId =
                referenciaId("users", 1);

            soporte.entityManager.clear();

            var resultado =
                soporte.participantes
                    .findByUsuario_IdOrderByCreatedAtDescIdDesc(
                        usuarioId,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                2L,
                resultado.getTotalElements()
            );

            assertEquals(
                List.of(segundo, primero),
                resultado.getContent()
                    .stream()
                    .map(PartidoParticipante::getId)
                    .toList()
            );
        });
    }

    @Test
    void consultaInscripcionesPorUsuarioYEstado() {

        enRollback(() -> {

            PartidoAbierto partido1 =
                crearPartido(
                    0, 0,
                    ModalidadPartido.FUTBOL_5,
                    EstadoPartido.ABIERTO,
                    FECHA_BASE, 18
                );

            PartidoAbierto partido2 =
                crearPartido(
                    0, 0,
                    ModalidadPartido.FUTBOL_5,
                    EstadoPartido.ABIERTO,
                    FECHA_BASE, 19
                );

            Long aceptado = crearParticipante(
                partido1, 1,
                EstadoParticipante.ACEPTADO
            ).getId();

            crearParticipante(
                partido2, 1,
                EstadoParticipante.PENDIENTE
            );

            crearParticipante(
                partido1, 2,
                EstadoParticipante.ACEPTADO
            );

            Long usuarioId =
                referenciaId("users", 1);

            soporte.entityManager.clear();

            var resultado =
                soporte.participantes
                    .findByUsuario_IdAndEstadoOrderByCreatedAtDescIdDesc(
                        usuarioId,
                        EstadoParticipante.ACEPTADO,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                1L,
                resultado.getTotalElements()
            );

            assertEquals(
                aceptado,
                resultado.getContent()
                    .get(0)
                    .getId()
            );

            assertEquals(
                EstadoParticipante.ACEPTADO,
                resultado.getContent()
                    .get(0)
                    .getEstado()
            );
        });
    }
}
