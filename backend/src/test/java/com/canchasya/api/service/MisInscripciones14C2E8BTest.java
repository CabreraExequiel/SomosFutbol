package com.canchasya.api.service;

import com.canchasya.api.controller.MisInscripcionesController;
import com.canchasya.api.dto.MisInscripcionesPaginaResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import java.lang.reflect.Proxy;
import java.time.*;
import java.util.*;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.util.LinkedMultiValueMap;
import static org.junit.jupiter.api.Assertions.*;

class MisInscripciones14C2E8BTest {
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-23T21:00:00Z"),
            ZoneId.of("America/Argentina/Buenos_Aires"));
    private final LocalDate hoy = LocalDate.now(reloj);
    private final User sesion = usuario(2L);
    private User cuenta = usuario(2L);
    private final LinkedMultiValueMap<String, String> filtros = new LinkedMultiValueMap<>();
    private final List<PartidoParticipante> filas = new ArrayList<>();
    private final List<Object[]> totales = new ArrayList<>();
    private long total;
    private int lotes;
    private String consulta;
    private Object[] parametros;
    private Set<Long> esperados = Set.of(10L);

    // Dobles locales. Se rechaza toda operacion de repositorio no prevista.
    private static <T> T doble(Class<T> tipo, BiFunction<String, Object[], Object> llamada) {
        return tipo.cast(Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[]{tipo},
                (proxy, metodo, args) -> llamada.apply(metodo.getName(), args)));
    }

    private final MisInscripcionesController api = new MisInscripcionesController(
        new MisInscripcionesService(
            doble(UserRepository.class, (metodo, args) -> {
                assertEquals("findById", metodo);
                assertEquals(2L, args[0]);
                return Optional.ofNullable(cuenta);
            }),
            doble(MisInscripcionesRepository.class, (metodo, args) -> {
                assertTrue(Set.of("todas", "activas", "historial").contains(metodo));
                assertEquals(2L, args[0]);
                consulta = metodo;
                parametros = args;
                Pageable pagina = (Pageable) args[args.length - 1];
                return new PageImpl<>(filas, pagina, total);
            }),
            doble(PartidoListadoRepository.class, (metodo, args) -> {
                assertEquals("contarAceptados", metodo);
                assertEquals(esperados, Set.copyOf((Collection<?>) args[0]));
                lotes++;
                return totales;
            }), reloj));

    private static User usuario(long id) {
        var u = new User();
        u.setId(id);
        return u;
    }

    private PartidoParticipante agregar(EstadoParticipante estado) {
        long id = 10L + filas.size();
        var ciudad = new Ciudad();
        ciudad.setNombre("Concordia");
        ciudad.setProvincia("Entre Rios");
        var p = new PartidoAbierto();
        p.setId(id);
        p.setTitulo("Partido de prueba");
        p.setCiudad(ciudad);
        p.setUbicacion("Complejo 01");
        p.setOrganizador(usuario(1L));
        p.setEstado(EstadoPartido.ABIERTO);
        p.setTipoInscripcion(TipoInscripcionPartido.APROBACION);
        p.setModalidad(ModalidadPartido.FUTBOL_5);
        p.setFecha(hoy);
        p.setHoraInicio(LocalTime.of(19, 0));
        p.setHoraFin(LocalTime.of(20, 0));
        p.setCuposTotales(2);
        p.setVersion(3L);
        var i = new PartidoParticipante();
        i.setId(id + 200);
        i.setPartido(p);
        i.setUsuario(sesion);
        i.setEstado(estado);
        i.setPosicionPreferida(PosicionJugador.DEFENSOR);
        filas.add(i);
        total++;
        return i;
    }

    private MisInscripcionesPaginaResponse consultar() {
        return Objects.requireNonNull(api.listar(sesion, filtros).getBody());
    }

    private void error(HttpStatus esperado) {
        assertEquals(esperado, assertThrows(ApiException.class, this::consultar).getStatus());
    }

    @Test void sinSesion() {
        var ex = assertThrows(ApiException.class, () -> api.listar(null, filtros));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertNull(consulta);
    }

    @Test void identificadorInvalido() {
        sesion.setId(0L);
        error(HttpStatus.UNAUTHORIZED);
    }

    @Test void sesionSuspendida() {
        sesion.setSuspendido(true);
        error(HttpStatus.FORBIDDEN);
        assertNull(consulta);
    }

    @Test void cuentaEliminada() {
        cuenta = null;
        error(HttpStatus.UNAUTHORIZED);
        assertNull(consulta);
    }

    @Test void suspensionPosteriorAlLogin() {
        cuenta.setSuspendido(true);
        error(HttpStatus.FORBIDDEN);
        assertNull(consulta);
    }

    @Test void noAdmiteSeleccionarOtraCuenta() {
        filtros.add("usuarioId", "3");
        error(HttpStatus.BAD_REQUEST);
        assertNull(consulta);
    }

    @Test void filtrosRepetidos() {
        filtros.add("estado", "ACEPTADO");
        filtros.add("estado", "PENDIENTE");
        error(HttpStatus.BAD_REQUEST);
        assertNull(consulta);
    }

    @Test void filtrosDesconocidosOVacios() {
        for (String campo : List.of("vista", "estado")) {
            for (String valor : List.of(" ", "NO_EXISTE")) {
                filtros.clear();
                filtros.set(campo, valor);
                error(HttpStatus.BAD_REQUEST);
            }
        }
        assertNull(consulta);
    }

    @Test void limitesPagina() {
        for (String pagina : List.of("-1", "10001", "x", "9999999999999")) {
            filtros.set("pagina", pagina);
            error(HttpStatus.BAD_REQUEST);
        }
        assertNull(consulta);
    }

    @Test void limitesTamanio() {
        for (String valor : List.of("0", "-1", "51", "2.5")) {
            filtros.set("tamanio", valor);
            error(HttpStatus.BAD_REQUEST);
        }
        assertNull(consulta);
    }

    @Test void vaciaSinCacheNiConsultaDeCupos() {
        var r = api.listar(sesion, filtros);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("no-store", r.getHeaders().getCacheControl());
        var pagina = Objects.requireNonNull(r.getBody());
        assertTrue(pagina.contenido().isEmpty());
        assertEquals(0, pagina.pagina());
        assertEquals(20, pagina.tamanio());
        assertEquals(0L, pagina.totalElementos());
        assertEquals(0, lotes);
        assertEquals("todas", consulta);
        assertNull(parametros[1]);
    }

    @Test void conservaTotalesYOrdenDePagina() {
        agregar(EstadoParticipante.PENDIENTE);
        agregar(EstadoParticipante.ACEPTADO);
        esperados = Set.of(10L, 11L);
        totales.add(new Object[]{11L, 1L});
        filtros.set("pagina", "1");
        filtros.set("tamanio", "2");
        total = 7;
        var r = consultar();
        assertEquals(1, r.pagina());
        assertEquals(4, r.totalPaginas());
        assertEquals(7L, r.totalElementos());
        assertFalse(r.primera());
        assertFalse(r.ultima());
        assertEquals(List.of(10L, 11L), r.contenido().stream().map(i -> i.partidoId()).toList());
        assertEquals(2L, r.contenido().getFirst().cuposDisponibles());
        assertEquals(1L, r.contenido().getLast().cuposDisponibles());
        assertEquals(1, lotes);
    }

    @Test void activasPorEstadoConHoraArgentina() {
        filtros.set("vista", "activas");
        filtros.set("estado", "pendiente");
        agregar(EstadoParticipante.PENDIENTE);
        var r = consultar().contenido().getFirst();
        assertEquals("activas", consulta);
        assertEquals(EstadoParticipante.PENDIENTE, parametros[1]);
        assertEquals(LocalDate.of(2026, 12, 23), parametros[2]);
        assertEquals(LocalTime.of(18, 0), parametros[3]);
        assertTrue(r.activa());
        assertEquals("Concordia", r.ciudad());
        assertEquals(PosicionJugador.DEFENSOR, r.posicionPreferida());
    }

    @Test void historialPorEstado() {
        filtros.set("vista", "HISTORIAL");
        filtros.set("estado", "EXPULSADO");
        agregar(EstadoParticipante.EXPULSADO);
        var r = consultar().contenido().getFirst();
        assertEquals("historial", consulta);
        assertEquals(EstadoParticipante.EXPULSADO, parametros[1]);
        assertFalse(r.activa());
        assertNull(r.ubicacion());
    }

    @Test void todoEstadoDeSalidaEsHistorico() {
        for (var estado : List.of(EstadoParticipante.RECHAZADO,
                EstadoParticipante.RETIRADO, EstadoParticipante.EXPULSADO))
            assertFalse(MisInscripcionesService.activa(agregar(estado), LocalDateTime.now(reloj)));
    }

    @Test void pendienteAlInicioYaNoEsActiva() {
        var i = agregar(EstadoParticipante.PENDIENTE);
        i.getPartido().setHoraInicio(LocalTime.of(18, 0));
        assertFalse(consultar().contenido().getFirst().activa());
    }

    @Test void aceptadoEnCursoYAlFinal() {
        var i = agregar(EstadoParticipante.ACEPTADO);
        i.getPartido().setEstado(EstadoPartido.EN_CURSO);
        i.getPartido().setHoraInicio(LocalTime.of(17, 0));
        totales.add(new Object[]{10L, 1L});
        assertTrue(consultar().contenido().getFirst().activa());
        i.getPartido().setHoraFin(LocalTime.of(18, 0));
        assertFalse(consultar().contenido().getFirst().activa());
    }

    @Test void partidosTerminalesSinAcciones() {
        var i = agregar(EstadoParticipante.ACEPTADO);
        totales.add(new Object[]{10L, 1L});
        for (var estado : List.of(EstadoPartido.FINALIZADO, EstadoPartido.CANCELADO)) {
            i.getPartido().setEstado(estado);
            var r = consultar().contenido().getFirst();
            assertFalse(r.activa());
            assertNull(r.ubicacion());
        }
    }

    @Test void completoPuedeTenerPendiente() {
        agregar(EstadoParticipante.PENDIENTE).getPartido().setEstado(EstadoPartido.COMPLETO);
        totales.add(new Object[]{10L, 2L});
        var r = consultar().contenido().getFirst();
        assertEquals(0L, r.cuposDisponibles());
        assertTrue(r.activa());
        assertEquals(EstadoParticipante.PENDIENTE, r.estado());
    }

    @Test void filaAjenaNoSeExpone() {
        agregar(EstadoParticipante.RETIRADO).setUsuario(usuario(3L));
        error(HttpStatus.FORBIDDEN);
        assertEquals(0, lotes);
    }

    @Test void organizadorNoSeMezclaConJugador() {
        agregar(EstadoParticipante.ACEPTADO).getPartido().setOrganizador(sesion);
        error(HttpStatus.FORBIDDEN);
        assertEquals(0, lotes);
    }

    @Test void sobrecupoNoSePresentaComoNormal() {
        agregar(EstadoParticipante.ACEPTADO);
        totales.add(new Object[]{10L, 3L});
        error(HttpStatus.CONFLICT);
    }

    @Test void registroDuplicadoSeDetecta() {
        var p = agregar(EstadoParticipante.ACEPTADO).getPartido();
        agregar(EstadoParticipante.ACEPTADO).setPartido(p);
        error(HttpStatus.CONFLICT);
        assertEquals(0, lotes);
    }

    @Test void sinCamposDeTercerosNiIdentificadoresDeCuenta() {
        var nombres = Arrays.stream(MisInscripcionesPaginaResponse.Inscripcion.class.getRecordComponents())
                .map(c -> c.getName()).toList();
        assertTrue(Collections.disjoint(nombres, Set.of("usuarioId", "organizadorId", "email",
                "password", "telefono", "reservaId", "participantes", "eventos", "usuario")));
    }
}
