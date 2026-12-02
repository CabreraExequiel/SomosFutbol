package com.canchasya.api.service;

import com.canchasya.api.dto.ReservaResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.Role;
import com.canchasya.api.model.TipoNotificacion;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import com.canchasya.api.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 08D1: cancelar una reserva NO equivale a reembolsar el dinero.
 * Pruebas aisladas: solo Mockito, sin MySQL, API de Mercado Pago ni pagos reales.
 * Contrato del constructor confirmado con ReservaModoPago08C2Test de esta rama.
 */
class ReservaCancelacion08D1Test {
    private static final Long RESERVA_ID = 71L;
    private static final Instant AHORA = Instant.parse("2026-10-30T15:00:00Z");

    private ReservaRepository reservas;
    private PagoRepository pagos;
    private NotificacionService notificaciones;
    private BitacoraService bitacora;
    private ReservaService servicio;
    private Reserva reserva;
    private User jugador;
    private User dueno;
    private Pago pago;

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        pagos = mock(PagoRepository.class);
        notificaciones = mock(NotificacionService.class);
        bitacora = mock(BitacoraService.class);
        CanchaRepository canchas = mock(CanchaRepository.class);
        UserRepository usuarios = mock(UserRepository.class);
        DisponibilidadService disponibilidad = mock(DisponibilidadService.class);
        MercadoPagoCuentaService cuentasMp = mock(MercadoPagoCuentaService.class);
        Clock reloj = Clock.fixed(AHORA, ZoneId.of("America/Argentina/Buenos_Aires"));
        servicio = new ReservaService(reservas, canchas, usuarios, pagos, notificaciones,
                disponibilidad, reloj, cuentasMp, bitacora, mock(PromocionCanchaService.class));

        dueno = new User();
        dueno.setId(20L);
        dueno.setName("Dueno de prueba");
        jugador = new User();
        jugador.setId(30L);
        jugador.setName("Jugador de prueba");
        Cancha cancha = new Cancha();
        cancha.setId(10L);
        cancha.setNombre("Cancha 08D1");
        cancha.setDueno(dueno);
        reserva = new Reserva();
        reserva.setId(RESERVA_ID);
        reserva.setCancha(cancha);
        reserva.setUser(jugador);
        reserva.setFecha(LocalDate.of(2026, 11, 20));
        reserva.setHoraInicio(LocalTime.of(18, 0));
        reserva.setHoraFin(LocalTime.of(19, 0));
        reserva.setMonto(new BigDecimal("15000.00"));
        reserva.setPagoRequerido(true);
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setCreatedAt(AHORA);
        reserva.setExpiresAt(AHORA.plusSeconds(1800));

        pago = new Pago();
        pago.setId(51L);
        pago.setReserva(reserva);
        pago.setMonto(reserva.getMonto());
        pago.setEstado(EstadoPago.PENDIENTE);

        when(reservas.findByIdForUpdate(RESERVA_ID)).thenReturn(Optional.of(reserva));
        when(pagos.findByReservaIdForUpdate(RESERVA_ID)).thenReturn(Optional.of(pago));
        when(pagos.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(pago));
    }

    @Test
    void pagoAprobadoNoPermiteCancelarAunqueReservaEstePendiente() {
        pago.setEstado(EstadoPago.APROBADO);
        assertThrows(ApiException.class, () -> servicio.cancelar(RESERVA_ID, jugador));
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        comprobarSinEfectos();
    }

    @Test
    void pagoAprobadoNoPermiteCancelarReservaConfirmada() {
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        pago.setEstado(EstadoPago.APROBADO);
        assertThrows(ApiException.class, () -> servicio.cancelar(RESERVA_ID, jugador));
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        comprobarSinEfectos();
    }

    @Test
    void reservaPendienteConPagoPendientePuedeCancelarseSinReembolsar() {
        ReservaResponse respuesta = servicio.cancelar(RESERVA_ID, jugador);
        assertEquals(EstadoReserva.CANCELADA, respuesta.getEstado());
        assertEquals(EstadoPago.PENDIENTE, respuesta.getEstadoPago());
        assertEquals(EstadoPago.PENDIENTE, pago.getEstado());
        verify(reservas).save(reserva);
        verify(bitacora).evento("RESERVA_CANCELADA", "RESERVA", RESERVA_ID, jugador.getId());
        verify(notificaciones).crear(eq(dueno), eq(jugador), eq(TipoNotificacion.RESERVA),
                eq("Reserva cancelada"), anyString(), eq("/mis-canchas"), eq(RESERVA_ID));
        verify(pagos, never()).save(any(Pago.class));
    }

    @Test
    void reservaPendienteConPagoRechazadoPuedeCancelarseSinCambiarPago() {
        pago.setEstado(EstadoPago.RECHAZADO);
        ReservaResponse respuesta = servicio.cancelar(RESERVA_ID, jugador);
        assertEquals(EstadoReserva.CANCELADA, respuesta.getEstado());
        assertEquals(EstadoPago.RECHAZADO, respuesta.getEstadoPago());
        verify(reservas).save(reserva);
        verify(pagos, never()).save(any(Pago.class));
    }

    @Test
    void confirmadaNoSeCancelaAunqueElPagoSigaPendiente() {
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        assertThrows(ApiException.class, () -> servicio.cancelar(RESERVA_ID, jugador));
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        comprobarSinEfectos();
    }

    @Test
    void cancelarPorSegundaVezUnaReservaSinPagoEsIdempotente() {
        reserva.setEstado(EstadoReserva.CANCELADA);
        when(pagos.findByReservaIdForUpdate(RESERVA_ID)).thenReturn(Optional.empty());
        when(pagos.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());
        ReservaResponse respuesta = servicio.cancelar(RESERVA_ID, jugador);
        assertEquals(EstadoReserva.CANCELADA, respuesta.getEstado());
        assertNull(respuesta.getEstadoPago());
        comprobarSinEfectos();
    }

    @Test
    void reembolsadoYaCanceladoNoVuelveANotificarNiReembolsar() {
        reserva.setEstado(EstadoReserva.CANCELADA);
        pago.setEstado(EstadoPago.REEMBOLSADO);
        ReservaResponse respuesta = servicio.cancelar(RESERVA_ID, jugador);
        assertEquals(EstadoReserva.CANCELADA, respuesta.getEstado());
        assertEquals(EstadoPago.REEMBOLSADO, respuesta.getEstadoPago());
        comprobarSinEfectos();
    }

    @Test
    void usuarioAjenoNoPuedeCancelarReservaDeOtro() {
        User ajeno = new User();
        ajeno.setId(99L);
        ajeno.setName("Usuario ajeno");
        ajeno.setRole(Role.USUARIO);
        assertThrows(ApiException.class, () -> servicio.cancelar(RESERVA_ID, ajeno));
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        verify(pagos, never()).save(any(Pago.class));
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(notificaciones, bitacora);
    }

    @Test
    void reservaInexistenteNoGeneraEfectos() {
        when(reservas.findByIdForUpdate(9999L)).thenReturn(Optional.empty());
        assertThrows(ApiException.class, () -> servicio.cancelar(9999L, jugador));
        verify(pagos, never()).save(any(Pago.class));
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(notificaciones, bitacora);
    }

    private void comprobarSinEfectos() {
        verify(reservas, never()).save(any(Reserva.class));
        verify(pagos, never()).save(any(Pago.class));
        verifyNoInteractions(notificaciones, bitacora);
    }
}
