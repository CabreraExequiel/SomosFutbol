package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoEditarRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartidoEdicion14C2D2BTest {

    private PartidoAbiertoRepository partidos;
    private PartidoParticipanteRepository participantes;
    private PartidoEventoRepository eventos;
    private UserRepository usuarios;
    private CiudadRepository ciudades;

    private PartidoEdicionService servicio;

    private User organizador;
    private Ciudad ciudad;
    private PartidoAbierto partido;

    private static final LocalDate HOY =
        LocalDate.of(2026,12,5);

    private static final LocalDate FECHA =
        LocalDate.of(2026,12,7);

    @BeforeEach
    void preparar() {

        partidos =
            mock(PartidoAbiertoRepository.class);

        participantes =
            mock(PartidoParticipanteRepository.class);

        eventos =
            mock(PartidoEventoRepository.class);

        usuarios =
            mock(UserRepository.class);

        ciudades =
            mock(CiudadRepository.class);

        organizador = mock(User.class);

        when(organizador.getId())
            .thenReturn(1L);

        when(organizador.getName())
            .thenReturn("Organizador");

        when(organizador.isEnabled())
            .thenReturn(true);

        when(usuarios.findById(1L))
            .thenReturn(
                Optional.of(organizador)
            );

        ciudad = mock(Ciudad.class);

        when(ciudad.getId())
            .thenReturn(1L);

        when(ciudad.getNombre())
            .thenReturn("Concordia");

        when(ciudad.getProvincia())
            .thenReturn("Entre Rios");

        when(ciudades.findById(1L))
            .thenReturn(
                Optional.of(ciudad)
            );

        partido = new PartidoAbierto();

        partido.setId(100L);
        partido.setVersion(0L);

        partido.setOrganizador(organizador);

        partido.setCiudad(ciudad);

        partido.setTitulo(
            "Partido original"
        );

        partido.setDescripcion(
            "Descripcion original"
        );

        partido.setUbicacion(
            "Costanera"
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setEstado(
            EstadoPartido.ABIERTO
        );

        partido.setTipoInscripcion(
            TipoInscripcionPartido.APROBACION
        );

        partido.setFecha(FECHA);

        partido.setHoraInicio(
            LocalTime.of(20,0)
        );

        partido.setHoraFin(
            LocalTime.of(22,0)
        );

        partido.setCuposTotales(10);

        partido.setPrecioPorJugador(
            new BigDecimal("50.00")
        );

        when(partidos.findById(100L))
            .thenReturn(
                Optional.of(partido)
            );

        when(partidos.findByIdForUpdate(100L))
            .thenReturn(
                Optional.of(partido)
            );

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(1L);

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.PENDIENTE
            )
        ).thenReturn(0L);

        PartidoParticipante participaOrganizador =
            new PartidoParticipante();

        participaOrganizador.setPartido(partido);
        participaOrganizador.setUsuario(organizador);

        participaOrganizador.setEstado(
            EstadoParticipante.ACEPTADO
        );

        when(
            participantes.findByPartido_IdAndUsuario_Id(
                100L,
                1L
            )
        ).thenReturn(
            Optional.of(participaOrganizador)
        );

        when(
            partidos.saveAndFlush(
                any(PartidoAbierto.class)
            )
        ).thenAnswer(invocacion -> {

            PartidoAbierto guardado =
                invocacion.getArgument(0);

            // Simular incremento de version.
            // La version real se verificara con JPA.
            guardado.setVersion(
                guardado.getVersion() + 1L
            );

            return guardado;
        });

        Clock reloj = Clock.fixed(

            Instant.parse(
                "2026-12-05T15:00:00Z"
            ),

            ZoneId.of(
                "America/Argentina/Buenos_Aires"
            )
        );

        servicio = new PartidoEdicionService(

            partidos,
            participantes,
            eventos,
            usuarios,
            ciudades,
            reloj
        );
    }

    private PartidoEditarRequest datos(

        Long version,
        String titulo,
        String descripcion,
        ModalidadPartido modalidad,
        Long ciudadId,
        String ubicacion,
        LocalDate fecha,
        LocalTime inicio,
        LocalTime fin,
        Integer cupos,
        BigDecimal precio,
        TipoInscripcionPartido tipo

    ) {

        return new PartidoEditarRequest(

            version,
            titulo,
            descripcion,
            modalidad,
            ciudadId,
            ubicacion,
            fecha,
            inicio,
            fin,
            cupos,
            precio,
            tipo
        );
    }

    private PartidoEditarRequest normal(
        String titulo,
        int cupos
    ) {

        return datos(

            0L,
            titulo,
            "Descripcion original",
            ModalidadPartido.FUTBOL_5,
            1L,
            "Costanera",
            FECHA,
            LocalTime.of(20,0),
            LocalTime.of(22,0),
            cupos,
            new BigDecimal("50.00"),
            TipoInscripcionPartido.APROBACION
        );
    }

    private PartidoEditarRequest horario(

        LocalDate fecha,
        LocalTime inicio,
        LocalTime fin

    ) {

        return datos(

            0L,
            "Partido original",
            "Descripcion original",
            ModalidadPartido.FUTBOL_5,
            1L,
            "Costanera",
            fecha,
            inicio,
            fin,
            10,
            new BigDecimal("50.00"),
            TipoInscripcionPartido.APROBACION
        );
    }

    private PartidoEditarRequest precio(
        BigDecimal valor
    ) {

        return datos(

            0L,
            "Partido original",
            "Descripcion original",
            ModalidadPartido.FUTBOL_5,
            1L,
            "Costanera",
            FECHA,
            LocalTime.of(20,0),
            LocalTime.of(22,0),
            10,
            valor,
            TipoInscripcionPartido.APROBACION
        );
    }

    private void sinEscrituras() {

        verify(partidos,never())
            .saveAndFlush(
                any(PartidoAbierto.class)
            );

        verifyNoInteractions(eventos);
    }

    private void rechazar(

        User usuario,
        Long id,
        PartidoEditarRequest solicitud,
        HttpStatus esperado

    ) {

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.editar(
                    usuario,
                    id,
                    solicitud
                )
            );

        assertEquals(
            esperado,
            error.getStatus()
        );

        sinEscrituras();

        assertEquals(
            "Partido original",
            partido.getTitulo()
        );
    }

    // ==================================================
    // CONSULTA PRIVADA Y PERMISOS
    // ==================================================

    @Test
    void consultaAdministracionPropia() {

        var respuesta =
            servicio.consultar(
                organizador,
                100L
            );

        assertEquals(
            100L,
            respuesta.partido().id()
        );

        assertEquals(
            0L,
            respuesta.version()
        );

        assertTrue(
            respuesta.puedeEditar()
        );

        assertTrue(
            respuesta.puedeCancelar()
        );

        assertNull(
            respuesta.motivoNoEditable()
        );

        assertEquals(
            1L,
            respuesta.partido()
                .jugadoresAceptados()
        );

        assertEquals(
            9L,
            respuesta.partido()
                .cuposDisponibles()
        );

        sinEscrituras();

        verify(partidos,never())
            .findByIdForUpdate(anyLong());
    }

    @Test
    void consultaPartidoAntiguoSinPermitirEdicion() {

        partido.setFecha(
            HOY.minusDays(1)
        );

        var respuesta =
            servicio.consultar(
                organizador,
                100L
            );

        assertFalse(
            respuesta.puedeEditar()
        );

        assertNotNull(
            respuesta.motivoNoEditable()
        );

        sinEscrituras();
    }

    @Test
    void rechazaConsultaDeOtroUsuario() {

        User otro = otroUsuario();

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.consultar(
                    otro,
                    100L
                )
            );

        assertEquals(
            HttpStatus.FORBIDDEN,
            error.getStatus()
        );

        verifyNoInteractions(participantes);

        sinEscrituras();
    }

    private User otroUsuario() {

        User otro = mock(User.class);

        when(otro.getId())
            .thenReturn(2L);

        when(otro.isEnabled())
            .thenReturn(true);

        when(usuarios.findById(2L))
            .thenReturn(
                Optional.of(otro)
            );

        return otro;
    }

    @Test
    void rechazaEdicionAjena() {

        rechazar(
            otroUsuario(),
            100L,
            normal("Intento ajeno",10),
            HttpStatus.FORBIDDEN
        );

        verifyNoInteractions(participantes);
    }

    @Test
    void rechazaSinAutenticacion() {

        rechazar(
            null,
            100L,
            normal("Nuevo",10),
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(
            usuarios,
            participantes
        );

        verify(partidos,never())
            .findByIdForUpdate(anyLong());
    }

    @Test
    void rechazaIdentidadCero() {

        User invalido =
            mock(User.class);

        when(invalido.getId())
            .thenReturn(0L);

        rechazar(
            invalido,
            100L,
            normal("Nuevo",10),
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(usuarios);
    }

    @Test
    void rechazaUsuarioSuspendido() {

        when(organizador.isEnabled())
            .thenReturn(false);

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.FORBIDDEN
        );
    }

    @Test
    void rechazaUsuarioEliminado() {

        when(usuarios.findById(1L))
            .thenReturn(
                Optional.empty()
            );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.FORBIDDEN
        );
    }

    @Test
    void rechazaUsuarioSuspendidoEnBase() {

        User suspendido =
            mock(User.class);

        when(suspendido.isEnabled())
            .thenReturn(false);

        when(usuarios.findById(1L))
            .thenReturn(
                Optional.of(suspendido)
            );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.FORBIDDEN
        );
    }

    @Test
    void rechazaPartidoInexistente() {

        when(partidos.findByIdForUpdate(999L))
            .thenReturn(
                Optional.empty()
            );

        rechazar(
            organizador,
            999L,
            normal("Nuevo",10),
            HttpStatus.NOT_FOUND
        );
    }

    @Test
    void rechazaIdentificadorInvalido() {

        rechazar(
            organizador,
            -1L,
            normal("Nuevo",10),
            HttpStatus.BAD_REQUEST
        );
    }

    // ==================================================
    // ESTADOS Y RESTRICCIONES
    // ==================================================

    @Test
    void rechazaPartidoCancelado() {

        partido.setEstado(
            EstadoPartido.CANCELADO
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaPartidoFinalizado() {

        partido.setEstado(
            EstadoPartido.FINALIZADO
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaPartidoEnCurso() {

        partido.setEstado(
            EstadoPartido.EN_CURSO
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaHorarioOriginalSuperado() {

        partido.setFecha(HOY);

        partido.setHoraInicio(
            LocalTime.of(11,0)
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaInicioExactamenteActual() {

        partido.setFecha(HOY);

        partido.setHoraInicio(
            LocalTime.of(12,0)
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaEdicionVinculadaAReserva() {

        partido.setReserva(
            mock(Reserva.class)
        );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaVersionDesactualizada() {

        partido.setVersion(1L);

        rechazar(
            organizador,
            100L,
            normal("Version antigua",10),
            HttpStatus.CONFLICT
        );

        verifyNoInteractions(participantes);
    }

    // ==================================================
    // VALIDACION DE DATOS
    // ==================================================

    @Test
    void rechazaSolicitudNula() {

        rechazar(
            organizador,
            100L,
            null,
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaTituloVacio() {

        rechazar(
            organizador,
            100L,
            normal("   ",10),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaTituloExcesivo() {

        rechazar(
            organizador,
            100L,
            normal("a".repeat(121),10),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaCuposInferioresAlMinimo() {

        rechazar(
            organizador,
            100L,
            normal("Nuevo",1),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaCuposSuperioresAModalidad() {

        rechazar(
            organizador,
            100L,
            normal("Nuevo",11),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaReducirCuposOcupados() {

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(5L);

        rechazar(
            organizador,
            100L,
            normal("Nuevo",4),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaFechaPasada() {

        rechazar(
            organizador,
            100L,
            horario(
                HOY.minusDays(1),
                LocalTime.of(20,0),
                LocalTime.of(22,0)
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaNuevoInicioExactamenteActual() {

        rechazar(
            organizador,
            100L,
            horario(
                HOY,
                LocalTime.of(12,0),
                LocalTime.of(14,0)
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaHorarioInvertido() {

        rechazar(
            organizador,
            100L,
            horario(
                FECHA,
                LocalTime.of(22,0),
                LocalTime.of(20,0)
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaHorarioConSegundos() {

        rechazar(
            organizador,
            100L,
            horario(
                FECHA,
                LocalTime.of(20,0,30),
                LocalTime.of(22,0)
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaFechaSuperiorAUnAnio() {

        rechazar(
            organizador,
            100L,
            horario(
                HOY.plusYears(1).plusDays(1),
                LocalTime.of(20,0),
                LocalTime.of(22,0)
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaPrecioNegativo() {

        rechazar(
            organizador,
            100L,
            precio(
                new BigDecimal("-1.00")
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaPrecioConTresDecimales() {

        rechazar(
            organizador,
            100L,
            precio(
                new BigDecimal("50.001")
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaPrecioExcesivo() {

        rechazar(
            organizador,
            100L,
            precio(
                new BigDecimal("10000000000.00")
            ),
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaCiudadInexistente() {

        when(ciudades.findById(1L))
            .thenReturn(
                Optional.empty()
            );

        rechazar(
            organizador,
            100L,
            normal("Nuevo",10),
            HttpStatus.BAD_REQUEST
        );
    }

    // ==================================================
    // EDICIONES PERMITIDAS Y AUDITORIA
    // ==================================================

    @Test
    void editaTituloYConservaIdentidad() {

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                normal("Titulo actualizado",10)
            );

        assertEquals(
            "Titulo actualizado",
            respuesta.partido().titulo()
        );

        assertEquals(
            100L,
            respuesta.partido().id()
        );

        assertEquals(
            1L,
            respuesta.partido().organizadorId()
        );

        assertEquals(
            1L,
            respuesta.version()
        );

        assertSame(
            organizador,
            partido.getOrganizador()
        );

        assertEquals(
            1L,
            respuesta.partido().jugadoresAceptados()
        );

        assertEquals(
            9L,
            respuesta.partido().cuposDisponibles()
        );

        verify(partidos,times(1))
            .saveAndFlush(partido);

        ArgumentCaptor<PartidoEvento> captor =
            ArgumentCaptor.forClass(
                PartidoEvento.class
            );

        verify(eventos,times(1))
            .saveAndFlush(captor.capture());

        PartidoEvento evento =
            captor.getValue();

        assertEquals(
            TipoEventoPartido.PARTIDO_EDITADO,
            evento.getTipoEvento()
        );

        assertSame(
            partido,
            evento.getPartido()
        );

        assertSame(
            organizador,
            evento.getActor()
        );

        verify(participantes,never())
            .saveAndFlush(any(PartidoParticipante.class));
    }

    @Test
    void noGeneraEventosSinCambios() {

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                normal("Partido original",10)
            );

        assertEquals(
            0L,
            respuesta.version()
        );

        sinEscrituras();
    }

    @Test
    void permiteHorarioNuevoSinOtrosParticipantes() {

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                horario(
                    FECHA.plusDays(1),
                    LocalTime.of(18,0),
                    LocalTime.of(20,0)
                )
            );

        assertEquals(
            FECHA.plusDays(1),
            respuesta.partido().fecha()
        );

        assertEquals(
            LocalTime.of(18,0),
            respuesta.partido().horaInicio()
        );

        verify(eventos,times(1))
            .saveAndFlush(any(PartidoEvento.class));
    }

    @Test
    void permitePartidoMismoDiaEnElFuturo() {

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                horario(
                    HOY,
                    LocalTime.of(15,0),
                    LocalTime.of(17,0)
                )
            );

        assertEquals(
            HOY,
            respuesta.partido().fecha()
        );

        assertEquals(
            LocalTime.of(15,0),
            respuesta.partido().horaInicio()
        );
    }

    @Test
    void rechazaCambioHorarioConOtrosAceptados() {

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(2L);

        rechazar(
            organizador,
            100L,
            horario(
                FECHA.plusDays(1),
                LocalTime.of(20,0),
                LocalTime.of(22,0)
            ),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void rechazaCambioPrecioConSolicitudesPendientes() {

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.PENDIENTE
            )
        ).thenReturn(1L);

        rechazar(
            organizador,
            100L,
            precio(
                new BigDecimal("100.00")
            ),
            HttpStatus.CONFLICT
        );
    }

    @Test
    void permiteTituloConOtrosAceptados() {

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(3L);

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                normal("Titulo corregido",10)
            );

        assertEquals(
            "Titulo corregido",
            respuesta.partido().titulo()
        );

        assertEquals(
            3L,
            respuesta.partido().jugadoresAceptados()
        );
    }

    @Test
    void completaPartidoAlReducirCapacidad() {

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(5L);

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                normal("Partido original",5)
            );

        assertEquals(
            EstadoPartido.COMPLETO,
            respuesta.partido().estado()
        );

        assertEquals(
            0L,
            respuesta.partido().cuposDisponibles()
        );

        ArgumentCaptor<PartidoEvento> captor =
            ArgumentCaptor.forClass(
                PartidoEvento.class
            );

        verify(eventos,times(2))
            .saveAndFlush(captor.capture());

        assertEquals(
            TipoEventoPartido.PARTIDO_EDITADO,
            captor.getAllValues().get(0).getTipoEvento()
        );

        assertEquals(
            TipoEventoPartido.PARTIDO_COMPLETO,
            captor.getAllValues().get(1).getTipoEvento()
        );
    }

    @Test
    void reabrePartidoAlAmpliarCapacidad() {

        partido.setEstado(
            EstadoPartido.COMPLETO
        );

        partido.setCuposTotales(5);

        when(
            participantes.countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            )
        ).thenReturn(5L);

        var respuesta =
            servicio.editar(
                organizador,
                100L,
                normal("Partido original",10)
            );

        assertEquals(
            EstadoPartido.ABIERTO,
            respuesta.partido().estado()
        );

        assertEquals(
            5L,
            respuesta.partido().cuposDisponibles()
        );

        ArgumentCaptor<PartidoEvento> captor =
            ArgumentCaptor.forClass(
                PartidoEvento.class
            );

        verify(eventos,times(2))
            .saveAndFlush(captor.capture());

        assertEquals(
            TipoEventoPartido.PARTIDO_REABIERTO,
            captor.getAllValues().get(1).getTipoEvento()
        );
    }

    @Test
    void bloqueaAntesDeConsultarParticipantes() {

        servicio.editar(
            organizador,
            100L,
            normal("Nuevo titulo",10)
        );

        InOrder orden =
            inOrder(
                partidos,
                participantes,
                eventos
            );

        orden.verify(partidos)
            .findByIdForUpdate(100L);

        orden.verify(participantes)
            .countByPartido_IdAndEstado(
                100L,
                EstadoParticipante.ACEPTADO
            );

        orden.verify(partidos)
            .saveAndFlush(partido);

        orden.verify(eventos)
            .saveAndFlush(
                any(PartidoEvento.class)
            );
    }
}
