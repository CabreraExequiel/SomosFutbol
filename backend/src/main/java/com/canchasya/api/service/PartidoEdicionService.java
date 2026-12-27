package com.canchasya.api.service;

import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartidoEdicionService {

    private final PartidoAbiertoRepository partidos;

    private final PartidoParticipanteRepository participantes;

    private final PartidoEventoRepository eventos;

    private final UserRepository usuarios;

    private final CiudadRepository ciudades;

    private final Clock appClock;

    @Transactional(readOnly = true)
    public PartidoAdministracionResponse consultar(

        User autenticado,
        Long partidoId

    ) {

        User organizador =
            verificarUsuario(autenticado);

        validarId(partidoId);

        PartidoAbierto partido =
            partidos.findById(partidoId)
                .orElseThrow(() -> error(
                    "Partido no encontrado.",
                    HttpStatus.NOT_FOUND
                ));

        verificarPropietario(
            partido,
            organizador
        );

        long aceptados =
            contarAceptados(partido);

        return respuesta(
            partido,
            aceptados
        );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoAdministracionResponse editar(

        User autenticado,
        Long partidoId,
        PartidoEditarRequest datos

    ) {

        User organizador =
            verificarUsuario(autenticado);

        validarId(partidoId);

        // El bloqueo se obtiene antes de consultar
        // participantes o modificar el encuentro.
        PartidoAbierto partido =
            partidos.findByIdForUpdate(partidoId)
                .orElseThrow(() -> error(
                    "Partido no encontrado.",
                    HttpStatus.NOT_FOUND
                ));

        verificarPropietario(
            partido,
            organizador
        );

        LocalDateTime ahora =
            LocalDateTime.now(appClock);

        String motivo =
            motivoNoEditable(partido, ahora);

        if (motivo != null) {

            throw error(
                motivo,
                HttpStatus.CONFLICT
            );
        }

        validar(datos, ahora);

        if (!Objects.equals(
            partido.getVersion(),
            datos.version()
        )) {

            throw error(
                "El partido fue modificado. Actualiza los datos antes de continuar.",
                HttpStatus.CONFLICT
            );
        }

        long aceptados =
            contarAceptados(partido);

        if (datos.cuposTotales() < aceptados) {

            throw error(
                "No podes reducir los cupos por debajo de los jugadores aceptados.",
                HttpStatus.CONFLICT
            );
        }

        Ciudad ciudad =
            ciudades.findById(datos.ciudadId())
                .orElseThrow(() -> error(
                    "La ciudad seleccionada no existe.",
                    HttpStatus.BAD_REQUEST
                ));

        String titulo =
            datos.titulo().strip();

        String descripcion =
            textoOpcional(datos.descripcion());

        String ubicacion =
            datos.ubicacion().strip();

        // Determinar si existen cambios que afecten
        // las condiciones ofrecidas a otros jugadores.
        boolean cambioCondiciones =
            partido.getModalidad() != datos.modalidad()
            || !Objects.equals(
                partido.getCiudad().getId(),
                datos.ciudadId()
            )
            || !Objects.equals(
                partido.getUbicacion(),
                ubicacion
            )
            || !Objects.equals(
                partido.getFecha(),
                datos.fecha()
            )
            || !Objects.equals(
                partido.getHoraInicio(),
                datos.horaInicio()
            )
            || !Objects.equals(
                partido.getHoraFin(),
                datos.horaFin()
            )
            || !mismoPrecio(
                partido.getPrecioPorJugador(),
                datos.precioPorJugador()
            )
            || partido.getTipoInscripcion()
                != datos.tipoInscripcion();

        long organizadorAceptado =
            participantes
                .findByPartido_IdAndUsuario_Id(
                    partido.getId(),
                    organizador.getId()
                )
                .filter(p ->
                    p.getEstado()
                        == EstadoParticipante.ACEPTADO
                )
                .isPresent() ? 1L : 0L;

        long otrosAceptados =
            Math.max(
                0L,
                aceptados - organizadorAceptado
            );

        long pendientes =
            participantes.countByPartido_IdAndEstado(
                partido.getId(),
                EstadoParticipante.PENDIENTE
            );

        if (cambioCondiciones &&
            (otrosAceptados > 0 || pendientes > 0)) {

            throw error(
                "No podes cambiar las condiciones del partido mientras existan otros jugadores aceptados o solicitudes pendientes.",
                HttpStatus.CONFLICT
            );
        }

        EstadoPartido estadoAnterior =
            partido.getEstado();

        EstadoPartido estadoNuevo =
            aceptados >= datos.cuposTotales()
                ? EstadoPartido.COMPLETO
                : EstadoPartido.ABIERTO;

        boolean huboCambios =
            cambioCondiciones
            || !Objects.equals(
                partido.getTitulo(),
                titulo
            )
            || !Objects.equals(
                partido.getDescripcion(),
                descripcion
            )
            || !Objects.equals(
                partido.getCuposTotales(),
                datos.cuposTotales()
            )
            || estadoAnterior != estadoNuevo;

        // Evitar eventos de auditoria duplicados
        // cuando no se modifico ningun dato.
        if (!huboCambios) {

            return respuesta(
                partido,
                aceptados
            );
        }

        // Comprobar nuevamente el horario antes
        // de realizar la modificacion.
        LocalDateTime ahoraFinal =
            LocalDateTime.now(appClock);

        if (motivoNoEditable(
            partido,
            ahoraFinal
        ) != null) {

            throw error(
                "El partido ya no puede editarse.",
                HttpStatus.CONFLICT
            );
        }

        validar(datos, ahoraFinal);

        partido.setTitulo(titulo);

        partido.setDescripcion(descripcion);

        partido.setModalidad(
            datos.modalidad()
        );

        partido.setCiudad(ciudad);

        partido.setUbicacion(ubicacion);

        partido.setFecha(datos.fecha());

        partido.setHoraInicio(
            datos.horaInicio()
        );

        partido.setHoraFin(
            datos.horaFin()
        );

        partido.setCuposTotales(
            datos.cuposTotales()
        );

        partido.setPrecioPorJugador(
            datos.precioPorJugador()
        );

        partido.setTipoInscripcion(
            datos.tipoInscripcion()
        );

        partido.setEstado(
            estadoNuevo
        );

        PartidoAbierto actualizado =
            partidos.saveAndFlush(partido);

        registrarEvento(

            actualizado,

            organizador,

            TipoEventoPartido.PARTIDO_EDITADO,

            "Datos del partido actualizados"
        );

        if (estadoAnterior != estadoNuevo) {

            registrarEvento(

                actualizado,

                organizador,

                estadoNuevo == EstadoPartido.COMPLETO
                    ? TipoEventoPartido.PARTIDO_COMPLETO
                    : TipoEventoPartido.PARTIDO_REABIERTO,

                "Estado actualizado por cambio de capacidad"
            );
        }

        return respuesta(
            actualizado,
            aceptados
        );
    }

    private User verificarUsuario(
        User autenticado
    ) {

        if (autenticado == null ||
            autenticado.getId() == null ||
            autenticado.getId() <= 0L) {

            throw error(
                "Debes iniciar sesion.",
                HttpStatus.UNAUTHORIZED
            );
        }

        if (!autenticado.isEnabled()) {

            throw error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            );
        }

        User usuario =
            usuarios.findById(
                autenticado.getId()
            ).orElseThrow(() -> error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            ));

        if (!usuario.isEnabled()) {

            throw error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            );
        }

        return usuario;
    }

    private void validarId(
        Long partidoId
    ) {

        if (partidoId == null ||
            partidoId <= 0L) {

            throw error(
                "Identificador de partido invalido.",
                HttpStatus.BAD_REQUEST
            );
        }
    }

    private void verificarPropietario(

        PartidoAbierto partido,
        User organizador

    ) {

        if (!Objects.equals(
            partido.getOrganizador().getId(),
            organizador.getId()
        )) {

            throw error(
                "No podes administrar este partido.",
                HttpStatus.FORBIDDEN
            );
        }
    }

    private boolean estadoAdministrable(
        PartidoAbierto partido
    ) {

        return partido.getEstado()
                    == EstadoPartido.ABIERTO

            || partido.getEstado()
                    == EstadoPartido.COMPLETO;
    }

    private boolean inicioFuturo(

        PartidoAbierto partido,
        LocalDateTime ahora

    ) {

        return LocalDateTime.of(

            partido.getFecha(),
            partido.getHoraInicio()

        ).isAfter(ahora);
    }

    private String motivoNoEditable(

        PartidoAbierto partido,
        LocalDateTime ahora

    ) {

        if (!estadoAdministrable(partido)) {

            return "El estado actual no permite editar el partido.";
        }

        if (!inicioFuturo(partido, ahora)) {

            return "El horario de inicio ya fue alcanzado.";
        }

        if (partido.getReserva() != null) {

            return "La edicion de partidos vinculados a reservas todavia no esta habilitada.";
        }

        return null;
    }

    private long contarAceptados(
        PartidoAbierto partido
    ) {

        return participantes.countByPartido_IdAndEstado(

            partido.getId(),

            EstadoParticipante.ACEPTADO
        );
    }

    private void validar(

        PartidoEditarRequest datos,
        LocalDateTime ahora

    ) {

        if (datos == null) {

            throw invalido(
                "Solicitud requerida."
            );
        }

        if (datos.version() == null ||
            datos.version() < 0L) {

            throw invalido(
                "Version del partido invalida."
            );
        }

        validarTexto(
            datos.titulo(),
            120,
            "Titulo"
        );

        validarTexto(
            datos.ubicacion(),
            255,
            "Ubicacion"
        );

        if (datos.descripcion() != null &&
            datos.descripcion().length() > 2000) {

            throw invalido(
                "La descripcion supera los 2000 caracteres."
            );
        }

        if (datos.modalidad() == null ||
            datos.tipoInscripcion() == null) {

            throw invalido(
                "Completa los datos obligatorios."
            );
        }

        if (datos.ciudadId() == null ||
            datos.ciudadId() <= 0) {

            throw invalido(
                "Ciudad invalida."
            );
        }

        int maximo =
            datos.modalidad().getCuposMaximos();

        if (datos.cuposTotales() == null ||
            datos.cuposTotales() < 2 ||
            datos.cuposTotales() > maximo) {

            throw invalido(
                "Los cupos deben estar entre 2 y "
                    + maximo + "."
            );
        }

        if (datos.fecha() == null ||
            datos.horaInicio() == null ||
            datos.horaFin() == null) {

            throw invalido(
                "Fecha y horarios obligatorios."
            );
        }

        LocalTime inicio =
            datos.horaInicio();

        LocalTime fin =
            datos.horaFin();

        if (inicio.getNano() != 0 ||
            fin.getNano() != 0 ||
            inicio.getSecond() != 0 ||
            fin.getSecond() != 0) {

            throw invalido(
                "Los horarios deben expresarse en horas y minutos."
            );
        }

        if (!fin.isAfter(inicio)) {

            throw invalido(
                "La hora final debe ser posterior al inicio."
            );
        }

        if (!LocalDateTime.of(
            datos.fecha(),
            inicio
        ).isAfter(ahora)) {

            throw invalido(
                "El partido debe comenzar en el futuro."
            );
        }

        if (datos.fecha().isAfter(
            ahora.toLocalDate().plusYears(1)
        )) {

            throw invalido(
                "No podes programar partidos con mas de un anio de anticipacion."
            );
        }

        BigDecimal precio =
            datos.precioPorJugador();

        if (precio != null &&
            (
                precio.signum() < 0
                || precio.scale() > 2
                || precio.compareTo(
                    new BigDecimal("9999999999.99")
                ) > 0
            )) {

            throw invalido(
                "Precio por jugador invalido."
            );
        }
    }

    private void validarTexto(

        String texto,
        int maximo,
        String campo

    ) {

        if (texto == null ||
            texto.isBlank() ||
            texto.length() > maximo) {

            throw invalido(
                campo + " invalido."
            );
        }
    }

    private String textoOpcional(
        String texto
    ) {

        return texto == null || texto.isBlank()
            ? null
            : texto.strip();
    }

    private boolean mismoPrecio(

        BigDecimal anterior,
        BigDecimal nuevo

    ) {

        if (anterior == null ||
            nuevo == null) {

            return anterior == nuevo;
        }

        return anterior.compareTo(nuevo) == 0;
    }

    private void registrarEvento(

        PartidoAbierto partido,
        User actor,
        TipoEventoPartido tipo,
        String detalle

    ) {

        PartidoEvento evento =
            new PartidoEvento();

        evento.setPartido(partido);

        evento.setActor(actor);

        evento.setTipoEvento(tipo);

        evento.setDetalle(detalle);

        eventos.saveAndFlush(evento);
    }

    private PartidoAdministracionResponse respuesta(

        PartidoAbierto partido,
        long aceptados

    ) {

        LocalDateTime ahora =
            LocalDateTime.now(appClock);

        String motivo =
            motivoNoEditable(
                partido,
                ahora
            );

        long disponibles =
            Math.max(
                0L,
                partido.getCuposTotales() - aceptados
            );

        PartidoListadoResponse resumen =
            new PartidoListadoResponse(

                partido.getId(),
                partido.getTitulo(),
                partido.getDescripcion(),

                partido.getModalidad(),
                partido.getEstado(),
                partido.getTipoInscripcion(),

                partido.getFecha(),
                partido.getHoraInicio(),
                partido.getHoraFin(),

                partido.getCiudad().getId(),
                partido.getCiudad().getNombre(),
                partido.getCiudad().getProvincia(),
                partido.getUbicacion(),

                partido.getOrganizador().getId(),
                partido.getOrganizador().getName(),

                partido.getCuposTotales(),
                aceptados,
                disponibles,

                partido.getPrecioPorJugador(),

                partido.getReserva() != null
            );

        return new PartidoAdministracionResponse(

            resumen,

            partido.getVersion(),

            motivo == null,

            motivo == null,

            motivo
        );
    }

    private ApiException invalido(
        String mensaje
    ) {

        return error(
            mensaje,
            HttpStatus.BAD_REQUEST
        );
    }

    private ApiException error(

        String mensaje,
        HttpStatus estado

    ) {

        return new ApiException(
            mensaje,
            estado
        );
    }
}
