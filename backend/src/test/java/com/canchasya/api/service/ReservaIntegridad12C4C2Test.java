package com.canchasya.api.service;

import com.canchasya.api.dto.CotizacionCanchaResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReservaIntegridad12C4C2Test {

    private static final Instant AHORA =
            Instant.parse("2026-10-30T13:00:00Z");

    private static final Clock RELOJ = Clock.fixed(
            AHORA,
            ZoneId.of("America/Argentina/Buenos_Aires")
    );

    private static final LocalDate FECHA =
            LocalDate.of(2026, 11, 10);

    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private UserRepository usuarios;
    private DisponibilidadService disponibilidad;
    private NotificacionService notificaciones;
    private BitacoraService bitacora;
    private PromocionCanchaService promociones;

    private ReservaService servicio;
    private ReservaRequest solicitud;
    private User jugador;
    private User dueno;
    private Cancha cancha;

    @BeforeEach
    void configurar() {

        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        usuarios = mock(UserRepository.class);

        PagoRepository pagos = mock(PagoRepository.class);

        disponibilidad = mock(DisponibilidadService.class);
        notificaciones = mock(NotificacionService.class);
        bitacora = mock(BitacoraService.class);
        promociones = mock(PromocionCanchaService.class);

        MercadoPagoCuentaService cuentasMp =
                mock(MercadoPagoCuentaService.class);

        dueno = new User();
        dueno.setId(20L);
        dueno.setName("Dueno de prueba");
        dueno.setAliasMercadoPago("alias.test");

        jugador = new User();
        jugador.setId(30L);
        jugador.setName("Jugador de prueba");

        cancha = new Cancha();
        cancha.setId(10L);
        cancha.setNombre("Cancha 12C4C2");
        cancha.setDueno(dueno);
        cancha.setActiva(true);
        cancha.setPrecioHora(new BigDecimal("27000.00"));

        solicitud = new ReservaRequest();
        solicitud.setCanchaId(10L);
        solicitud.setFecha(FECHA);
        solicitud.setHoraInicio(LocalTime.of(15, 0));
        solicitud.setHoraFin(LocalTime.of(16, 0));

        when(canchas.findDuenoIdByCanchaId(10L))
                .thenReturn(Optional.of(20L));

        when(usuarios.findByIdForUpdate(20L))
                .thenReturn(Optional.of(dueno));

        when(canchas.findByIdForUpdate(10L))
                .thenReturn(Optional.of(cancha));

        when(promociones.cotizar(
                eq(10L),
                any(LocalDate.class),
                any(LocalTime.class),
                any(LocalTime.class)
        )).thenReturn(new CotizacionCanchaResponse(
                10L,
                new BigDecimal("27000.00"),
                new BigDecimal("27000.00"),
                0,
                null
        ));

        when(reservas.findByCanchaIdAndFechaAndEstadoIn(
                eq(10L),
                eq(FECHA),
                anyList()
        )).thenReturn(List.of());

        when(reservas.save(any(Reserva.class)))
                .thenAnswer(invocacion -> {
                    Reserva reserva = invocacion.getArgument(0);
                    reserva.setId(900L);
                    return reserva;
                });

        servicio = new ReservaService(
                reservas,
                canchas,
                usuarios,
                pagos,
                notificaciones,
                disponibilidad,
                RELOJ,
                cuentasMp,
                bitacora,
                promociones
        );

        ReflectionTestUtils.setField(
                servicio, "paymentsEnabled", false
        );
    }

    private Reserva existente(
            int horaInicio,
            int minutoInicio,
            int horaFin,
            int minutoFin
    ) {
        Reserva reserva = new Reserva();
        reserva.setId(100L);
        reserva.setCancha(cancha);
        reserva.setUser(jugador);
        reserva.setFecha(FECHA);
        reserva.setHoraInicio(
                LocalTime.of(horaInicio, minutoInicio)
        );
        reserva.setHoraFin(
                LocalTime.of(horaFin, minutoFin)
        );
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setExpiresAt(AHORA.plusSeconds(3600));
        return reserva;
    }

    private void devolverExistentes(List<Reserva> existentes) {
        when(reservas.findByCanchaIdAndFechaAndEstadoIn(
                eq(10L),
                eq(FECHA),
                anyList()
        )).thenReturn(existentes);

        when(disponibilidad.ocupa(any(Reserva.class)))
                .thenReturn(true);
    }

    @Test
    void rechazaReservaConHorarioSuperpuesto() {

        devolverExistentes(List.of(
                existente(15, 30, 16, 30)
        ));

        ApiException error = assertThrows(
                ApiException.class,
                () -> servicio.crear(solicitud, jugador)
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());

        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(notificaciones, bitacora);
    }

    @Test
    void rechazaReservaQueContieneOtroTurno() {

        devolverExistentes(List.of(
                existente(15, 30, 16, 0)
        ));

        solicitud.setHoraFin(LocalTime.of(17, 0));

        ApiException error = assertThrows(
                ApiException.class,
                () -> servicio.crear(solicitud, jugador)
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());

        verify(reservas, never()).save(any(Reserva.class));
    }

    @Test
    void permiteTurnosConsecutivosSinSuperposicion() {

        devolverExistentes(List.of(
                existente(14, 0, 15, 0)
        ));

        ReservaResponse resultado =
                servicio.crear(solicitud, jugador);

        assertNotNull(resultado);
        assertEquals(900L, resultado.getId());
        assertEquals(
                EstadoReserva.PENDIENTE,
                resultado.getEstado()
        );

        verify(reservas, times(1))
                .save(any(Reserva.class));
    }

    @Test
    void reintentoDelMismoHorarioNoCreaDuplicado() {

        List<Reserva> persistidas = new ArrayList<>();

        when(reservas.findByCanchaIdAndFechaAndEstadoIn(
                eq(10L),
                eq(FECHA),
                anyList()
        )).thenAnswer(invocacion ->
                new ArrayList<>(persistidas)
        );

        when(disponibilidad.ocupa(any(Reserva.class)))
                .thenReturn(true);

        when(reservas.save(any(Reserva.class)))
                .thenAnswer(invocacion -> {
                    Reserva reserva = invocacion.getArgument(0);
                    reserva.setId(901L);
                    persistidas.add(reserva);
                    return reserva;
                });

        ReservaResponse primera =
                servicio.crear(solicitud, jugador);

        assertEquals(901L, primera.getId());

        ApiException error = assertThrows(
                ApiException.class,
                () -> servicio.crear(solicitud, jugador)
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(1, persistidas.size());

        verify(reservas, times(1))
                .save(any(Reserva.class));
    }

    @Test
    void horarioBloqueadoNoGeneraReserva() {

        doThrow(new ApiException(
                "Horario bloqueado",
                HttpStatus.CONFLICT
        )).when(disponibilidad).validarReserva(
                eq(10L),
                eq(FECHA),
                any(LocalTime.class),
                any(LocalTime.class)
        );

        ApiException error = assertThrows(
                ApiException.class,
                () -> servicio.crear(solicitud, jugador)
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());

        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(notificaciones, bitacora);
    }

    @Test
    void errorAlGuardarNoEjecutaEfectosPosteriores() {

        when(reservas.save(any(Reserva.class)))
                .thenThrow(new IllegalStateException(
                        "Falla de guardado simulada"
                ));

        assertThrows(
                IllegalStateException.class,
                () -> servicio.crear(solicitud, jugador)
        );

        verify(reservas, times(1))
                .save(any(Reserva.class));

        verifyNoInteractions(notificaciones, bitacora);
    }

    @Test
    void creacionDeclaraTransaccionReadCommitted()
            throws Exception {

        Transactional transaccion =
                ReservaService.class
                        .getMethod(
                                "crear",
                                ReservaRequest.class,
                                User.class
                        )
                        .getAnnotation(Transactional.class);

        assertNotNull(transaccion);

        assertEquals(
                Isolation.READ_COMMITTED,
                transaccion.isolation()
        );
    }
}
