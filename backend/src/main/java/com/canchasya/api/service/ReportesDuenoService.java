package com.canchasya.api.service;

import com.canchasya.api.dto.EstadisticasDuenoResponse;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 11D: exports limitados al propietario y a un intervalo de 93 dias.
 * No se exportan datos personales de los jugadores.
 * La validacion de propietarios, cancha y fechas se reutiliza de 11A.
 */
@Service
public class ReportesDuenoService {
    private final EstadisticasDuenoService estadisticas;
    private final ReservaRepository reservas;
    private final PagoRepository pagos;

    public ReportesDuenoService(EstadisticasDuenoService estadisticas,
                               ReservaRepository reservas,
                               PagoRepository pagos) {
        this.estadisticas = estadisticas;
        this.reservas = reservas;
        this.pagos = pagos;
    }

    @Transactional(readOnly = true)
    public byte[] reservasCsv(Long duenoId, LocalDate desde, LocalDate hasta, Long canchaId) {
        EstadisticasDuenoResponse resumen = estadisticas.consultar(duenoId, desde, hasta, canchaId);
        Set<Long> canchasPropias = idsCanchas(resumen);
        StringBuilder csv = nuevoCsv();
        linea(csv, "reserva_id", "cancha_id", "cancha", "fecha", "hora_inicio", "hora_fin",
                "estado_reserva", "monto_reserva_ars", "pago_acreditado_ars");

        if (canchasPropias.isEmpty()) return bytes(csv);
        Map<Long, BigDecimal> acreditados = new HashMap<>();
        for (Pago pago : pagos.buscarPagosAcreditadosDueno(duenoId, resumen.desde(), resumen.hasta())) {
            if (pago.getEstado() != EstadoPago.APROBADO || pago.getMonto() == null
                    || pago.getReserva() == null || pago.getReserva().getCancha() == null) continue;
            if (canchasPropias.contains(pago.getReserva().getCancha().getId())) {
                acreditados.merge(pago.getReserva().getId(), pago.getMonto(), BigDecimal::add);
            }
        }
        List<Reserva> delDueno = reservas.buscarParaEstadisticasDueno(duenoId, resumen.desde(), resumen.hasta());
        for (Reserva r : delDueno) {
            if (r.getCancha() == null || !canchasPropias.contains(r.getCancha().getId())) continue;
            linea(csv, num(r.getId()), num(r.getCancha().getId()), texto(r.getCancha().getNombre()),
                    texto(r.getFecha()), texto(r.getHoraInicio()), texto(r.getHoraFin()),
                    texto(r.getEstado()), num(r.getMonto()), num(acreditados.getOrDefault(r.getId(), BigDecimal.ZERO)));
        }
        return bytes(csv);
    }

    @Transactional(readOnly = true)
    public byte[] economicoCsv(Long duenoId, LocalDate desde, LocalDate hasta, Long canchaId) {
        EstadisticasDuenoResponse r = estadisticas.consultar(duenoId, desde, hasta, canchaId);
        StringBuilder csv = nuevoCsv();
        linea(csv, "desde", "hasta", "cancha_id", "cancha", "reservas_totales", "confirmadas",
                "pendientes", "canceladas", "valor_reservas_confirmadas_ars", "pagos_acreditados_ars");
        for (EstadisticasDuenoResponse.CanchaEstadistica c : r.canchas()) {
            linea(csv, texto(r.desde()), texto(r.hasta()), num(c.canchaId()), texto(c.canchaNombre()),
                    num(c.reservasTotales()), num(c.reservasConfirmadas()), num(c.reservasPendientes()),
                    num(c.reservasCanceladas()), num(c.montoReservasConfirmadas()), num(c.cobrosAcreditados()));
        }
        linea(csv, texto(r.desde()), texto(r.hasta()), "", "TOTAL", num(r.reservasTotales()),
                num(r.reservasConfirmadas()), num(r.reservasPendientes()), num(r.reservasCanceladas()),
                num(r.montoReservasConfirmadas()), num(r.cobrosAcreditados()));
        return bytes(csv);
    }

    @Transactional(readOnly = true)
    public byte[] ocupacionCsv(Long duenoId, LocalDate desde, LocalDate hasta, Long canchaId) {
        EstadisticasDuenoResponse r = estadisticas.consultar(duenoId, desde, hasta, canchaId);
        StringBuilder csv = nuevoCsv();
        linea(csv, "desde", "hasta", "cancha_id", "cancha", "horas_confirmadas",
                "horas_configuradas", "ocupacion_estimada_pct", "tipo_estimacion");
        final String aclaracion = "No descuenta bloqueos ni cambios historicos de horarios";
        for (EstadisticasDuenoResponse.CanchaEstadistica c : r.canchas()) {
            linea(csv, texto(r.desde()), texto(r.hasta()), num(c.canchaId()), texto(c.canchaNombre()),
                    num(c.horasConfirmadas()), num(c.horasConfiguradas()),
                    num(c.ocupacionEstimadaPct()), texto(aclaracion));
        }
        linea(csv, texto(r.desde()), texto(r.hasta()), "", "TOTAL", num(r.horasConfirmadas()),
                num(r.horasConfiguradas()), num(r.ocupacionEstimadaPct()), texto(aclaracion));
        return bytes(csv);
    }

    private static Set<Long> idsCanchas(EstadisticasDuenoResponse r) {
        Set<Long> ids = new HashSet<>();
        for (EstadisticasDuenoResponse.CanchaEstadistica c : r.canchas()) ids.add(c.canchaId());
        return ids;
    }

    /** BOM UTF-8 + sep=; para una apertura mas sencilla en Excel de Argentina. */
    private static StringBuilder nuevoCsv() { return new StringBuilder("\uFEFFsep=;\r\n"); }
    private static byte[] bytes(StringBuilder csv) { return csv.toString().getBytes(StandardCharsets.UTF_8); }
    private static String texto(Object o) { return o == null ? "" : String.valueOf(o); }
    private static String num(Object o) { return o == null ? "" : String.valueOf(o); }

    private static void linea(StringBuilder csv, String... valores) {
        for (int i = 0; i < valores.length; i++) {
            if (i > 0) csv.append(';');
            csv.append(celdaCsv(valores[i]));
        }
        csv.append("\r\n");
    }

    /** Neutraliza CSV/Formula Injection si un nombre de cancha comienza con =, +, -, @ o tabulador. */
    static String celdaCsv(String dato) {
        String v = dato == null ? "" : dato.replace('\r', ' ').replace('\n', ' ');
        String inicio = v.stripLeading();
        if (!inicio.isEmpty() && (inicio.charAt(0) == '=' || inicio.charAt(0) == '+'
                || inicio.charAt(0) == '-' || inicio.charAt(0) == '@'
                || inicio.charAt(0) == '\t')) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
