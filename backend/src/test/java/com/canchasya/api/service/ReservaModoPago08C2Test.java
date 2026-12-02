package com.canchasya.api.service;

import com.canchasya.api.dto.ReservaRequest;
import com.canchasya.api.dto.ReservaResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import com.canchasya.api.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 08C2: valida los dos modos existentes al crear una reserva.
 * No inicia Spring, no accede a MySQL ni a Mercado Pago; utiliza mocks en memoria.
 * No introduce nuevas rutas, opciones de pago ni migraciones.
 */
class ReservaModoPago08C2Test {
    private static final Instant AHORA = Instant.parse("2026-10-30T13:00:00Z");
    private static final Clock RELOJ = Clock.fixed(AHORA, ZoneId.of("America/Argentina/Buenos_Aires"));

    private ReservaRepository reservas;
    private UserRepository usuarios;
    private CanchaRepository canchas;
    private PagoRepository pagos;
    private NotificacionService notificaciones;
    private DisponibilidadService disponibilidad;
    private MercadoPagoCuentaService cuentasMp;
    private BitacoraService bitacora;
    private PromocionCanchaService promociones;
    private ReservaService servicio;
    private User jugador;
    private User dueno;
    private ReservaRequest solicitud;

    @BeforeEach
    void configurar() {
        reservas = mock(ReservaRepository.class);
        usuarios = mock(UserRepository.class);
        canchas = mock(CanchaRepository.class);
        pagos = mock(PagoRepository.class);
        notificaciones = mock(NotificacionService.class);
        disponibilidad = mock(DisponibilidadService.class);
        cuentasMp = mock(MercadoPagoCuentaService.class);
        bitacora = mock(BitacoraService.class);
        promociones = mock(PromocionCanchaService.class);

        dueno = new User();
        dueno.setId(20L);
        dueno.setName("Dueno de prueba");
        jugador = new User();
        jugador.setId(30L);
        jugador.setName("Jugador de prueba");
        Cancha cancha = new Cancha();
        cancha.setId(10L);
        cancha.setNombre("Cancha 08C2");
        cancha.setDueno(dueno);
        cancha.setPrecioHora(new BigDecimal("27000.00"));
        cancha.setActiva(true);
        when(canchas.findDuenoIdByCanchaId(10L)).thenReturn(Optional.of(20L));
        when(usuarios.findByIdForUpdate(20L)).thenReturn(Optional.of(dueno));
        when(canchas.findByIdForUpdate(10L)).thenReturn(Optional.of(cancha));
        when(promociones.cotizar(eq(10L), any(LocalDate.class), any(LocalTime.class), any(LocalTime.class)))
                .thenReturn(new com.canchasya.api.dto.CotizacionCanchaResponse(
                        10L, new BigDecimal("27000.00"), new BigDecimal("27000.00"), 0, null));
        when(reservas.findByCanchaIdAndFechaAndEstadoIn(eq(10L), any(LocalDate.class), anyList()))
                .thenReturn(List.of());
        when(reservas.save(any(Reserva.class))).thenAnswer(invocacion -> {
            Reserva r = invocacion.getArgument(0);
            r.setId(55L);
            return r;
        });

        solicitud = new ReservaRequest();
        solicitud.setCanchaId(10L);
        solicitud.setFecha(LocalDate.of(2026, 11, 10));
        solicitud.setHoraInicio(LocalTime.of(15, 0));
        solicitud.setHoraFin(LocalTime.of(16, 0));

        servicio = new ReservaService(reservas, canchas, usuarios, pagos, notificaciones,
                disponibilidad, RELOJ, cuentasMp, bitacora, promociones);
    }

    @Test
    void modoTransferenciaCreaReservaPendienteSinCheckout() {
        ReflectionTestUtils.setField(servicio, "paymentsEnabled", false);
        dueno.setAliasMercadoPago("alias.test");

        ReservaResponse resultado = servicio.crear(solicitud, jugador);

        assertEquals(55L, resultado.getId());
        assertEquals(EstadoReserva.PENDIENTE, resultado.getEstado());
        assertFalse(resultado.isPagoRequerido());
        assertNull(resultado.getEstadoPago());
        assertEquals(new BigDecimal("27000.00"), resultado.getMonto());
        assertEquals(AHORA.plusSeconds(1440L * 60), resultado.getExpiresAt());
        verifyNoInteractions(cuentasMp, pagos);
    }

    @Test
    void modoMercadoPagoCreaReservaPendienteMarcadaParaPagar() {
        ReflectionTestUtils.setField(servicio, "paymentsEnabled", true);
        when(cuentasMp.vinculada(20L)).thenReturn(true);

        ReservaResponse resultado = servicio.crear(solicitud, jugador);

        assertEquals(EstadoReserva.PENDIENTE, resultado.getEstado());
        assertTrue(resultado.isPagoRequerido());
        assertNull(resultado.getEstadoPago());
        assertEquals(AHORA.plusSeconds(15L * 60), resultado.getExpiresAt());
        verify(cuentasMp).vinculada(20L);
        verifyNoInteractions(pagos);
    }

    @Test
    void mercadoPagoSinCuentaVinculadaNoCreaReserva() {
        ReflectionTestUtils.setField(servicio, "paymentsEnabled", true);
        when(cuentasMp.vinculada(20L)).thenReturn(false);

        assertThrows(ApiException.class, () -> servicio.crear(solicitud, jugador));
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(pagos);
    }

    @Test
    void transferenciaSinCuentaCobroNoCreaReserva() {
        ReflectionTestUtils.setField(servicio, "paymentsEnabled", false);

        assertThrows(ApiException.class, () -> servicio.crear(solicitud, jugador));
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(pagos);
    }

    @Test
    void reservaMercadoPagoNoSeConfirmaAntesDePagar() {
        ReflectionTestUtils.setField(servicio, "paymentsEnabled", true);
        when(cuentasMp.vinculada(20L)).thenReturn(true);

        ReservaResponse resultado = servicio.crear(solicitud, jugador);

        assertTrue(resultado.isPagoRequerido());
        assertEquals(EstadoReserva.PENDIENTE, resultado.getEstado());
        verify(reservas).save(any(Reserva.class));
        verifyNoInteractions(pagos);
    }
}
