package com.canchasya.api.service;

import com.canchasya.api.dto.PromocionCanchaRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.PromocionCancha;
import com.canchasya.api.model.Role;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PromocionCanchaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Etapa 11C: pruebas unitarias de aislamiento entre propietarios.
 * No conecta con MySQL ni crea cuentas reales.
 */
class PromocionCanchaSeguridad11CTest {

    private PromocionCanchaRepository promociones;
    private CanchaRepository canchas;
    private PromocionCanchaService servicio;
    private User duenoA;
    private User duenoB;
    private Cancha canchaA;
    private PromocionCancha promocionA;

    @BeforeEach
    void preparar() {
        promociones = mock(PromocionCanchaRepository.class);
        canchas = mock(CanchaRepository.class);
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-27T12:00:00Z"),
                ZoneId.of("America/Argentina/Buenos_Aires"));
        servicio = new PromocionCanchaService(promociones, canchas, clock);

        duenoA = usuario(101L, Role.DUENO);
        duenoB = usuario(202L, Role.DUENO);
        canchaA = new Cancha();
        canchaA.setId(501L);
        canchaA.setDueno(duenoA);
        canchaA.setNombre("Cancha A");
        canchaA.setActiva(true);

        promocionA = new PromocionCancha();
        promocionA.setId(901L);
        promocionA.setCancha(canchaA);
        promocionA.setTitulo("Promo A");
        promocionA.setDescuentoPct(10);
        promocionA.setFechaDesde(LocalDate.of(2026, 11, 28));
        promocionA.setFechaHasta(LocalDate.of(2026, 11, 30));
        promocionA.setHoraInicio(LocalTime.of(15, 0));
        promocionA.setHoraFin(LocalTime.of(18, 0));
        promocionA.setActiva(true);
    }

    private static User usuario(Long id, Role rol) {
        User u = new User();
        u.setId(id);
        u.setRole(rol);
        return u;
    }

    private static PromocionCanchaRequest solicitud(Long canchaId) {
        return new PromocionCanchaRequest(
                canchaId, "Descuento de prueba", 15,
                LocalDate.of(2026, 11, 28),
                LocalDate.of(2026, 11, 30),
                LocalTime.of(16, 0),
                LocalTime.of(17, 0));
    }

    @Test
    void listarFiltraPorIdDelDuenoAutenticado() {
        when(promociones.findByCanchaDuenoIdOrderByIdDesc(duenoB.getId()))
                .thenReturn(List.of());

        assertTrue(servicio.listar(duenoB).isEmpty());
        verify(promociones).findByCanchaDuenoIdOrderByIdDesc(202L);
        verify(promociones, never()).findByCanchaDuenoIdOrderByIdDesc(101L);
    }

    @Test
    void crearEnCanchaAjenaResponde403SinGuardar() {
        when(canchas.findByIdForUpdate(501L)).thenReturn(Optional.of(canchaA));

        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.crear(solicitud(501L), duenoB));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verify(promociones, never()).save(any(PromocionCancha.class));
    }

    @Test
    void desactivarPromocionAjenaResponde403SinGuardar() {
        when(promociones.findById(901L)).thenReturn(Optional.of(promocionA));
        when(canchas.findByIdForUpdate(501L)).thenReturn(Optional.of(canchaA));

        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.desactivar(901L, duenoB));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertTrue(promocionA.isActiva());
        verify(promociones, never()).save(any(PromocionCancha.class));
    }

    @Test
    void jugadorNoPuedeListarPromocionesPrivadas() {
        User jugador = usuario(303L, Role.USUARIO);

        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.listar(jugador));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verifyNoInteractions(promociones);
    }

    @Test
    void administradorTampocoPuedeDesactivarLaPromoDeOtroDueno() {
        User admin = usuario(404L, Role.ADMINISTRADOR);
        when(promociones.findById(901L)).thenReturn(Optional.of(promocionA));
        when(canchas.findByIdForUpdate(501L)).thenReturn(Optional.of(canchaA));

        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.desactivar(901L, admin));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verify(promociones, never()).save(any(PromocionCancha.class));
    }

    @Test
    void duenoPropioPuedeDesactivarYSeGuardaElCambio() {
        when(promociones.findById(901L)).thenReturn(Optional.of(promocionA));
        when(canchas.findByIdForUpdate(501L)).thenReturn(Optional.of(canchaA));
        when(promociones.save(promocionA)).thenReturn(promocionA);

        var resultado = servicio.desactivar(901L, duenoA);

        assertFalse(resultado.activa());
        assertFalse(promocionA.isActiva());
        verify(promociones).save(promocionA);
    }
}
