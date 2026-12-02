package com.canchasya.api.service;

import com.canchasya.api.dto.EstadisticasDuenoResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import org.springframework.http.HttpStatus;

class ReportesDuenoService11DTest {
    private EstadisticasDuenoService estadisticas;
    private ReservaRepository reservas;
    private PagoRepository pagos;
    private ReportesDuenoService service;
    private final LocalDate desde = LocalDate.of(2026, 11, 1);
    private final LocalDate hasta = LocalDate.of(2026, 11, 30);

    @BeforeEach
    void iniciar() {
        estadisticas = mock(EstadisticasDuenoService.class);
        reservas = mock(ReservaRepository.class);
        pagos = mock(PagoRepository.class);
        service = new ReportesDuenoService(estadisticas, reservas, pagos);
    }

    private EstadisticasDuenoResponse resumen() {
        return new EstadisticasDuenoResponse(desde, hasta, 1, 1, 0, 0,
                new BigDecimal("24300.00"), BigDecimal.ZERO, new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("0.5"),
                List.of(new EstadisticasDuenoResponse.CanchaEstadistica(5L, "Futbol Club Norte", 1, 1, 0, 0,
                        new BigDecimal("24300.00"), BigDecimal.ZERO, new BigDecimal("1.00"),
                        new BigDecimal("200.00"), new BigDecimal("0.5"))));
    }

    @Test
    void soloIncluyeReservasDeCanchaAutorizada() {
        when(estadisticas.consultar(1L, desde, hasta, 5L)).thenReturn(resumen());
        Cancha propia = new Cancha(); propia.setId(5L); propia.setNombre("Futbol Club Norte");
        Cancha otra = new Cancha(); otra.setId(99L); otra.setNombre("Ajena");
        Reserva si = new Reserva(); si.setId(50L); si.setCancha(propia);
        si.setFecha(LocalDate.of(2026,11,30)); si.setHoraInicio(LocalTime.of(15,0));
        si.setHoraFin(LocalTime.of(16,0)); si.setEstado(EstadoReserva.CONFIRMADA);
        si.setMonto(new BigDecimal("24300.00"));
        Reserva no = new Reserva(); no.setId(51L); no.setCancha(otra);
        when(reservas.buscarParaEstadisticasDueno(1L, desde, hasta)).thenReturn(List.of(si, no));
        when(pagos.buscarPagosAcreditadosDueno(1L, desde, hasta)).thenReturn(List.of());
        String csv = new String(service.reservasCsv(1L, desde, hasta, 5L), StandardCharsets.UTF_8);
        assertThat(csv).contains("Futbol Club Norte", "24300.00", "50");
        assertThat(csv).doesNotContain("Ajena", "51");
        verify(reservas).buscarParaEstadisticasDueno(1L, desde, hasta);
    }

    @Test
    void rechazoDeCanchaAjenaInterrumpeElReporteAntesDeConsultarDatos() {
        when(estadisticas.consultar(1L, desde, hasta, 99L))
                .thenThrow(new ApiException("Cancha ajena", HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.reservasCsv(1L, desde, hasta, 99L))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(reservas, pagos);
    }

    @Test
    void reporteEconomicoNoConfundeConfirmadasConCobros() {
        when(estadisticas.consultar(1L, desde, hasta, null)).thenReturn(resumen());
        String csv = new String(service.economicoCsv(1L, desde, hasta, null), StandardCharsets.UTF_8);
        assertThat(csv).contains("valor_reservas_confirmadas_ars", "pagos_acreditados_ars");
        assertThat(csv).contains("24300.00", "TOTAL");
        assertThat(csv).contains("\"24300.00\";\"0\"");
    }

    @Test
    void reporteOcupacionIndicaQueEsEstimado() {
        when(estadisticas.consultar(1L, desde, hasta, null)).thenReturn(resumen());
        String csv = new String(service.ocupacionCsv(1L, desde, hasta, null), StandardCharsets.UTF_8);
        assertThat(csv).contains("ocupacion_estimada_pct", "cambios historicos de horarios", "TOTAL");
    }

    @Test
    void protegeFormulaInjectionYComillasEnCsv() {
        assertThat(ReportesDuenoService.celdaCsv("=HYPERLINK(1)")).isEqualTo("\"'=HYPERLINK(1)\"");
        assertThat(ReportesDuenoService.celdaCsv("=x\";abc")).isEqualTo("\"'=x\"\";abc\"");
        assertThat(ReportesDuenoService.celdaCsv("Nombre\nOtro")).isEqualTo("\"Nombre Otro\"");
    }
}
