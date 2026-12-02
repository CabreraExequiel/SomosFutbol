package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PromocionCanchaService {
    private final PromocionCanchaRepository promociones;
    private final CanchaRepository canchas;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<PromocionCanchaResponse> listar(User usuario) {
        validarRol(usuario);
        return promociones.findByCanchaDuenoIdOrderByIdDesc(usuario.getId())
                .stream().map(PromocionCanchaResponse::from).toList();
    }

    @Transactional
    public PromocionCanchaResponse crear(PromocionCanchaRequest pedido, User usuario) {
        validarRol(usuario);
        // Se bloquea la cancha para serializar las promociones del mismo propietario.
        Cancha cancha = canchas.findByIdForUpdate(pedido.canchaId())
                .orElseThrow(() -> error("Cancha no encontrada", HttpStatus.NOT_FOUND));
        validarDueno(cancha, usuario);
        if (!cancha.isActiva()) throw error("Activá la cancha antes de crear promociones", HttpStatus.CONFLICT);
        if (pedido.titulo() == null || pedido.titulo().isBlank() || pedido.titulo().length() > 80
                || pedido.descuentoPct() == null || pedido.descuentoPct() < 5 || pedido.descuentoPct() > 50
                || pedido.fechaDesde() == null || pedido.fechaHasta() == null
                || pedido.horaInicio() == null || pedido.horaFin() == null)
            throw error("Revisá los datos de la promoción", HttpStatus.UNPROCESSABLE_ENTITY);
        LocalDate hoy = LocalDate.now(clock);
        if (pedido.fechaDesde().isBefore(hoy) || pedido.fechaHasta().isBefore(pedido.fechaDesde())
                || pedido.fechaHasta().isAfter(hoy.plusDays(90)))
            throw error("La promoción debe estar entre hoy y los próximos 90 días", HttpStatus.UNPROCESSABLE_ENTITY);
        if (!pedido.horaFin().isAfter(pedido.horaInicio())
                || pedido.horaInicio().getSecond() != 0 || pedido.horaFin().getSecond() != 0
                || pedido.horaInicio().getMinute() % 30 != 0 || pedido.horaFin().getMinute() % 30 != 0
                || pedido.horaInicio().getNano() != 0 || pedido.horaFin().getNano() != 0
                || Duration.between(pedido.horaInicio(), pedido.horaFin()).toMinutes() < 30)
            throw error("Usá horarios de 30 minutos dentro del mismo día", HttpStatus.UNPROCESSABLE_ENTITY);

        boolean solapada = promociones.findByCanchaIdAndActivaTrue(cancha.getId()).stream().anyMatch(p ->
                !p.getFechaHasta().isBefore(pedido.fechaDesde()) && !p.getFechaDesde().isAfter(pedido.fechaHasta())
                        && p.getHoraInicio().isBefore(pedido.horaFin()) && p.getHoraFin().isAfter(pedido.horaInicio()));
        if (solapada) throw error("Ya existe una promoción activa en esas fechas y horas", HttpStatus.CONFLICT);

        PromocionCancha promo = new PromocionCancha();
        promo.setCancha(cancha);
        promo.setTitulo(pedido.titulo().trim());
        promo.setDescuentoPct(pedido.descuentoPct());
        promo.setFechaDesde(pedido.fechaDesde());
        promo.setFechaHasta(pedido.fechaHasta());
        promo.setHoraInicio(pedido.horaInicio());
        promo.setHoraFin(pedido.horaFin());
        promo.setActiva(true);
        return PromocionCanchaResponse.from(promociones.save(promo));
    }

    @Transactional
    public PromocionCanchaResponse desactivar(Long id, User usuario) {
        validarRol(usuario);
        PromocionCancha promo = promociones.findById(id)
                .orElseThrow(() -> error("Promoción no encontrada", HttpStatus.NOT_FOUND));
        // No conceder permisos globales al administrador: la gestión es exclusiva del dueño.
        canchas.findByIdForUpdate(promo.getCancha().getId())
                .orElseThrow(() -> error("Cancha no encontrada", HttpStatus.NOT_FOUND));
        validarDueno(promo.getCancha(), usuario);
        promo.setActiva(false);
        return PromocionCanchaResponse.from(promociones.save(promo));
    }

    @Transactional(readOnly = true)
    public CotizacionCanchaResponse cotizar(Long canchaId, LocalDate fecha, LocalTime inicio, LocalTime fin) {
        Cancha cancha = canchas.findById(canchaId)
                .orElseThrow(() -> error("Cancha no encontrada", HttpStatus.NOT_FOUND));
        if (!cancha.isActiva()) throw error("Cancha no disponible", HttpStatus.NOT_FOUND);
        if (fecha == null || inicio == null || fin == null || !fin.isAfter(inicio))
            throw error("Fecha u horario inválidos", HttpStatus.UNPROCESSABLE_ENTITY);
        long minutos = Duration.between(inicio, fin).toMinutes();
        if (minutos < 30 || minutos > 240 || minutos % 30 != 0 || inicio.getMinute()%30 != 0
                || fin.getMinute()%30 != 0 || inicio.getSecond()!=0 || fin.getSecond()!=0)
            throw error("Seleccioná intervalos de 30 minutos entre 30 minutos y 4 horas", HttpStatus.UNPROCESSABLE_ENTITY);
        BigDecimal base = cancha.getPrecioHora().multiply(BigDecimal.valueOf(minutos))
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        PromocionCancha promo = promociones.findByCanchaIdAndActivaTrue(canchaId).stream()
                .filter(p -> !fecha.isBefore(p.getFechaDesde()) && !fecha.isAfter(p.getFechaHasta())
                        && !inicio.isBefore(p.getHoraInicio()) && !fin.isAfter(p.getHoraFin()))
                .findFirst().orElse(null);
        if (promo == null) return new CotizacionCanchaResponse(canchaId, base, base, 0, null);
        BigDecimal finalPrecio = base.multiply(BigDecimal.valueOf(100L - promo.getDescuentoPct()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new CotizacionCanchaResponse(canchaId, base, finalPrecio, promo.getDescuentoPct(), promo.getTitulo());
    }

    private void validarRol(User usuario) {
        if (usuario == null || (usuario.getRole() != Role.DUENO && usuario.getRole() != Role.ADMINISTRADOR))
            throw error("Solo los propietarios pueden gestionar promociones", HttpStatus.FORBIDDEN);
    }
    private void validarDueno(Cancha cancha, User usuario) {
        if (!cancha.getDueno().getId().equals(usuario.getId()))
            throw error("No tenés permiso sobre esta cancha", HttpStatus.FORBIDDEN);
    }
    private ApiException error(String mensaje, HttpStatus estado) { return new ApiException(mensaje, estado); }
}
