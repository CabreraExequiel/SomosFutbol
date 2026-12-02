package com.canchasya.api.service;

import com.canchasya.api.dto.EstadisticasDuenoResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.HorarioDisponible;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.HorarioDisponibleRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class EstadisticasDuenoService {
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final int MAX_DIAS = 93;

    private final CanchaRepository canchaRepository;
    private final ReservaRepository reservaRepository;
    private final PagoRepository pagoRepository;
    private final HorarioDisponibleRepository horarioRepository;

    public EstadisticasDuenoService(CanchaRepository canchaRepository,
                                    ReservaRepository reservaRepository,
                                    PagoRepository pagoRepository,
                                    HorarioDisponibleRepository horarioRepository) {
        this.canchaRepository = canchaRepository;
        this.reservaRepository = reservaRepository;
        this.pagoRepository = pagoRepository;
        this.horarioRepository = horarioRepository;
    }

    /**
     * Los minutos de ocupacion se basan en reservas confirmadas y horarios semanales configurados.
     * No descuenta bloqueos excepcionales ni cambios historicos de agenda: es una estimacion,
     * no un porcentaje de disponibilidad real ni un indicador de dinero cobrado.
     */
    @Transactional(readOnly = true)
    public EstadisticasDuenoResponse consultar(Long duenoId, LocalDate desde, LocalDate hasta, Long canchaId) {
        if (duenoId == null) throw new ApiException("Iniciá sesión para consultar tus estadísticas", HttpStatus.UNAUTHORIZED);
        LocalDate fin = hasta != null ? hasta : LocalDate.now(ZONA);
        LocalDate inicio = desde != null ? desde : fin.minusDays(29);
        long dias = ChronoUnit.DAYS.between(inicio, fin) + 1;
        if (dias < 1 || dias > MAX_DIAS) {
            throw new ApiException("Seleccioná un rango válido de hasta 93 días", HttpStatus.BAD_REQUEST);
        }

        List<Cancha> propias = canchaRepository.findByDuenoId(duenoId);
        if (canchaId != null && propias.stream().noneMatch(c -> canchaId.equals(c.getId()))) {
            throw new ApiException("No se encontró una cancha de tu complejo con ese identificador", HttpStatus.NOT_FOUND);
        }
        List<Cancha> seleccionadas = propias.stream()
                .filter(c -> canchaId == null || canchaId.equals(c.getId()))
                .toList();
        Map<Long, Acumulador> porCancha = new LinkedHashMap<>();
        for (Cancha c : seleccionadas) porCancha.put(c.getId(), new Acumulador(c.getId(), c.getNombre()));

        if (!porCancha.isEmpty()) {
            for (Reserva r : reservaRepository.buscarParaEstadisticasDueno(duenoId, inicio, fin)) {
                Acumulador a = porCancha.get(r.getCancha().getId());
                if (a == null) continue;
                a.total++;
                if (r.getEstado() == EstadoReserva.CONFIRMADA) {
                    a.confirmadas++;
                    if (r.getMonto() != null) a.montoConfirmadas = a.montoConfirmadas.add(r.getMonto());
                    a.minutosConfirmados += minutosEntre(r.getHoraInicio(), r.getHoraFin());
                } else if (r.getEstado() == EstadoReserva.PENDIENTE) a.pendientes++;
                else if (r.getEstado() == EstadoReserva.CANCELADA) a.canceladas++;
            }
            for (Pago p : pagoRepository.buscarPagosAcreditadosDueno(duenoId, inicio, fin)) {
                Acumulador a = porCancha.get(p.getReserva().getCancha().getId());
                if (a != null && p.getEstado() == EstadoPago.APROBADO && p.getMonto() != null) {
                    a.cobros = a.cobros.add(p.getMonto());
                }
            }
            List<Long> ids = new ArrayList<>(porCancha.keySet());
            Map<Long, List<HorarioDisponible>> horarios = new HashMap<>();
            for (HorarioDisponible h : horarioRepository.findByCanchaIdIn(ids)) {
                horarios.computeIfAbsent(h.getCancha().getId(), id -> new ArrayList<>()).add(h);
            }
            for (LocalDate fecha = inicio; !fecha.isAfter(fin); fecha = fecha.plusDays(1)) {
                int dia = fecha.getDayOfWeek().getValue() % 7; // 0 domingo a 6 sabado
                for (Acumulador a : porCancha.values()) {
                    for (HorarioDisponible h : horarios.getOrDefault(a.id, List.of())) {
                        if (h.getDiaSemana() != null && h.getDiaSemana() == dia) {
                            a.minutosConfigurados += minutosEntre(h.getHoraInicio(), h.getHoraFin());
                        }
                    }
                }
            }
        }

        Acumulador total = new Acumulador(null, "Todas las canchas");
        List<EstadisticasDuenoResponse.CanchaEstadistica> detalle = new ArrayList<>();
        for (Acumulador a : porCancha.values()) {
            total.sumar(a);
            detalle.add(a.detalle());
        }
        return new EstadisticasDuenoResponse(inicio, fin, total.total, total.confirmadas,
                total.pendientes, total.canceladas, total.montoConfirmadas, total.cobros,
                horas(total.minutosConfirmados), horas(total.minutosConfigurados),
                ocupacion(total.minutosConfirmados, total.minutosConfigurados), detalle);
    }

    private static long minutosEntre(LocalTime inicio, LocalTime fin) {
        if (inicio == null || fin == null || !fin.isAfter(inicio)) return 0;
        return Duration.between(inicio, fin).toMinutes();
    }

    private static BigDecimal horas(long minutos) {
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal ocupacion(long ocupados, long configurados) {
        if (configurados <= 0) return BigDecimal.ZERO;
        return BigDecimal.valueOf(ocupados).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(configurados), 1, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(100));
    }

    private static final class Acumulador {
        final Long id;
        final String nombre;
        long total, confirmadas, pendientes, canceladas, minutosConfirmados, minutosConfigurados;
        BigDecimal montoConfirmadas = BigDecimal.ZERO;
        BigDecimal cobros = BigDecimal.ZERO;

        Acumulador(Long id, String nombre) { this.id = id; this.nombre = nombre; }

        void sumar(Acumulador otra) {
            total += otra.total;
            confirmadas += otra.confirmadas;
            pendientes += otra.pendientes;
            canceladas += otra.canceladas;
            minutosConfirmados += otra.minutosConfirmados;
            minutosConfigurados += otra.minutosConfigurados;
            montoConfirmadas = montoConfirmadas.add(otra.montoConfirmadas);
            cobros = cobros.add(otra.cobros);
        }

        EstadisticasDuenoResponse.CanchaEstadistica detalle() {
            return new EstadisticasDuenoResponse.CanchaEstadistica(id, nombre, total, confirmadas,
                    pendientes, canceladas, montoConfirmadas, cobros,
                    horas(minutosConfirmados), horas(minutosConfigurados),
                    ocupacion(minutosConfirmados, minutosConfigurados));
        }
    }
}
