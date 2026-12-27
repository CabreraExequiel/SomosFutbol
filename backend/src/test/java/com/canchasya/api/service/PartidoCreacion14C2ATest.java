package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoCrearRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PartidoCreacion14C2ATest {

    private PartidoAbiertoRepository partidos;

    private PartidoParticipanteRepository participantes;

    private PartidoEventoRepository eventos;

    private UserRepository usuarios;

    private CiudadRepository ciudades;

    private PartidoCreacionService servicio;

    private User usuario;

    private Ciudad ciudad;

    @BeforeEach
    void preparar() {

        partidos = mock(
            PartidoAbiertoRepository.class
        );

        participantes = mock(
            PartidoParticipanteRepository.class
        );

        eventos = mock(
            PartidoEventoRepository.class
        );

        usuarios = mock(
            UserRepository.class
        );

        ciudades = mock(
            CiudadRepository.class
        );

        usuario = mock(User.class);

        when(usuario.getId())
            .thenReturn(10L);

        when(usuario.getName())
            .thenReturn("Organizador de prueba");

        when(usuario.isEnabled())
            .thenReturn(true);

        ciudad = mock(Ciudad.class);

        when(ciudad.getId())
            .thenReturn(20L);

        when(ciudad.getNombre())
            .thenReturn("Ciudad de prueba");

        when(ciudad.getProvincia())
            .thenReturn("Provincia de prueba");

        when(usuarios.findById(10L))
            .thenReturn(Optional.of(usuario));

        when(ciudades.findById(20L))
            .thenReturn(Optional.of(ciudad));

        when(partidos.saveAndFlush(
            any(PartidoAbierto.class)
        )).thenAnswer(invocacion -> {

            PartidoAbierto partido =
                invocacion.getArgument(0);

            partido.setId(100L);

            return partido;
        });

        Clock reloj = Clock.fixed(

            Instant.parse(
                "2026-12-05T15:00:00Z"
            ),

            ZoneId.of(
                "America/Argentina/Buenos_Aires"
            )
        );

        servicio = new PartidoCreacionService(

            partidos,
            participantes,
            eventos,
            usuarios,
            ciudades,
            reloj
        );
    }

    private PartidoCrearRequest datos(

        String titulo,
        LocalDate fecha,
        LocalTime inicio,
        LocalTime fin,
        Integer cupos,
        BigDecimal precio,
        Boolean participa

    ) {

        return new PartidoCrearRequest(

            titulo,

            "Descripcion de prueba",

            ModalidadPartido.FUTBOL_5,

            20L,

            "Ubicacion de prueba",

            fecha,

            inicio,
            fin,

            cupos,

            precio,

            TipoInscripcionPartido.APROBACION,

            participa
        );
    }

    private PartidoCrearRequest normal(
        boolean participa
    ) {

        return datos(

            "Partido de prueba",

            LocalDate.of(2026, 12, 11),

            LocalTime.of(20, 0),

            LocalTime.of(21, 0),

            10,

            new BigDecimal("3500.00"),

            participa
        );
    }

    private void sinEscrituras() {

        verifyNoInteractions(
            partidos,
            participantes,
            eventos
        );
    }

    private void rechazar(
        PartidoCrearRequest datos
    ) {

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.crear(usuario, datos)
            );

        assertEquals(
            HttpStatus.BAD_REQUEST,
            error.getStatus()
        );

        sinEscrituras();
    }

    @Test
    void creaPartidoSinOrganizadorParticipante() {

        var respuesta =
            servicio.crear(
                usuario,
                normal(false)
            );

        assertEquals(100L, respuesta.id());

        assertEquals(
            EstadoPartido.ABIERTO,
            respuesta.estado()
        );

        assertEquals(
            0L,
            respuesta.jugadoresAceptados()
        );

        assertEquals(
            10L,
            respuesta.cuposDisponibles()
        );

        assertFalse(
            respuesta.vinculadoAReserva()
        );

        verifyNoInteractions(participantes);

        verify(eventos, times(1))
            .saveAndFlush(any(PartidoEvento.class));
    }

    @Test
    void organizadorParticipanteOcupaUnCupo() {

        var respuesta =
            servicio.crear(
                usuario,
                normal(true)
            );

        assertEquals(
            1L,
            respuesta.jugadoresAceptados()
        );

        assertEquals(
            9L,
            respuesta.cuposDisponibles()
        );

        var captor =
            ArgumentCaptor.forClass(
                PartidoParticipante.class
            );

        verify(participantes)
            .saveAndFlush(captor.capture());

        assertSame(
            usuario,
            captor.getValue().getUsuario()
        );

        assertEquals(
            EstadoParticipante.ACEPTADO,
            captor.getValue().getEstado()
        );

        assertEquals(
            PosicionJugador.CUALQUIERA,
            captor.getValue().getPosicionPreferida()
        );

        verify(eventos, times(2))
            .saveAndFlush(any(PartidoEvento.class));
    }

    @Test
    void registraEventoDeCreacion() {

        servicio.crear(
            usuario,
            normal(false)
        );

        var captor =
            ArgumentCaptor.forClass(
                PartidoEvento.class
            );

        verify(eventos)
            .saveAndFlush(captor.capture());

        assertEquals(
            TipoEventoPartido.PARTIDO_CREADO,
            captor.getValue().getTipoEvento()
        );

        assertSame(
            usuario,
            captor.getValue().getActor()
        );
    }

    @Test
    void rechazaUsuarioNoAutenticado() {

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.crear(
                    null,
                    normal(false)
                )
            );

        assertEquals(
            HttpStatus.UNAUTHORIZED,
            error.getStatus()
        );

        sinEscrituras();
    }

    @Test
    void rechazaUsuarioSuspendido() {

        when(usuario.isEnabled())
            .thenReturn(false);

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.crear(
                    usuario,
                    normal(false)
                )
            );

        assertEquals(
            HttpStatus.FORBIDDEN,
            error.getStatus()
        );

        sinEscrituras();
    }

    @Test
    void rechazaUsuarioSuspendidoEnBase() {

        User suspendido =
            mock(User.class);

        when(suspendido.isEnabled())
            .thenReturn(false);

        when(usuarios.findById(10L))
            .thenReturn(
                Optional.of(suspendido)
            );

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.crear(
                    usuario,
                    normal(false)
                )
            );

        assertEquals(
            HttpStatus.FORBIDDEN,
            error.getStatus()
        );

        sinEscrituras();
    }

    @Test
    void rechazaCiudadInexistente() {

        when(ciudades.findById(20L))
            .thenReturn(Optional.empty());

        rechazar(normal(false));
    }

    @Test
    void rechazaTituloVacio() {

        rechazar(datos(
            "   ",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaTituloDemasiadoLargo() {

        rechazar(datos(
            "A".repeat(121),
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaFechaPasada() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,4),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaHorarioPasadoDelMismoDia() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,5),
            LocalTime.of(10,0),
            LocalTime.of(11,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void permiteHorarioFuturoDelMismoDia() {

        var respuesta = servicio.crear(
            usuario,
            datos(
                "Partido",
                LocalDate.of(2026,12,5),
                LocalTime.of(20,0),
                LocalTime.of(21,0),
                10,
                BigDecimal.ZERO,
                false
            )
        );

        assertEquals(
            LocalTime.of(20,0),
            respuesta.horaInicio()
        );
    }

    @Test
    void rechazaHoraFinalAnterior() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(19,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaHorarioDeDuracionCero() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(20,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaHorarioConSegundos() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0,15),
            LocalTime.of(21,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaCuposSuperioresAModalidad() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            11,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaMenosDeDosCupos() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            1,
            BigDecimal.ZERO,
            false
        ));
    }

    @Test
    void rechazaPrecioNegativo() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            new BigDecimal("-1.00"),
            false
        ));
    }

    @Test
    void rechazaPrecioConTresDecimales() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2026,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            new BigDecimal("3500.123"),
            false
        ));
    }

    @Test
    void permitePartidoGratuito() {

        var respuesta = servicio.crear(
            usuario,
            datos(
                "Partido gratuito",
                LocalDate.of(2026,12,11),
                LocalTime.of(20,0),
                LocalTime.of(21,0),
                10,
                BigDecimal.ZERO,
                false
            )
        );

        assertEquals(
            BigDecimal.ZERO,
            respuesta.precioPorJugador()
        );
    }

    @Test
    void permitePrecioPorConfirmar() {

        var respuesta = servicio.crear(
            usuario,
            datos(
                "Partido",
                LocalDate.of(2026,12,11),
                LocalTime.of(20,0),
                LocalTime.of(21,0),
                10,
                null,
                false
            )
        );

        assertNull(
            respuesta.precioPorJugador()
        );
    }

    @Test
    void rechazaFechaExcesivamenteFutura() {

        rechazar(datos(
            "Partido",
            LocalDate.of(2099,12,11),
            LocalTime.of(20,0),
            LocalTime.of(21,0),
            10,
            BigDecimal.ZERO,
            false
        ));
    }
}
