package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MisPartidos14C2D1Test {

    private PartidoAbiertoRepository partidos;

    private PartidoListadoRepository listado;

    private UserRepository usuarios;

    private MisPartidosService servicio;

    private User usuario;

    private Ciudad ciudad;

    @BeforeEach
    void preparar() {

        partidos = mock(
            PartidoAbiertoRepository.class
        );

        listado = mock(
            PartidoListadoRepository.class
        );

        usuarios = mock(
            UserRepository.class
        );

        servicio = new MisPartidosService(
            partidos,
            listado,
            usuarios
        );

        usuario = mock(User.class);

        when(usuario.getId())
            .thenReturn(1L);

        when(usuario.getName())
            .thenReturn("Organizador de prueba");

        when(usuario.isEnabled())
            .thenReturn(true);

        when(usuarios.findById(1L))
            .thenReturn(Optional.of(usuario));

        ciudad = mock(Ciudad.class);

        when(ciudad.getId())
            .thenReturn(1L);

        when(ciudad.getNombre())
            .thenReturn("Concordia");

        when(ciudad.getProvincia())
            .thenReturn("Entre Rios");
    }

    private PartidoAbierto partido(

        long id,
        EstadoPartido estado,
        LocalDate fecha

    ) {

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setId(id);

        partido.setOrganizador(usuario);

        partido.setCiudad(ciudad);

        partido.setTitulo(
            "Partido de prueba " + id
        );

        partido.setDescripcion(
            "Descripcion de prueba"
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setEstado(estado);

        partido.setTipoInscripcion(
            TipoInscripcionPartido.APROBACION
        );

        partido.setFecha(fecha);

        partido.setHoraInicio(
            LocalTime.of(20, 0)
        );

        partido.setHoraFin(
            LocalTime.of(21, 0)
        );

        partido.setUbicacion(
            "Ubicacion de prueba"
        );

        partido.setCuposTotales(10);

        partido.setPrecioPorJugador(
            new BigDecimal("3500.00")
        );

        return partido;
    }

    private void devolver(
        List<PartidoAbierto> contenido
    ) {

        when(
            partidos
                .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                    1L,
                    PageRequest.of(0, 20)
                )
        ).thenReturn(
            new PageImpl<>(
                contenido,
                PageRequest.of(0, 20),
                contenido.size()
            )
        );
    }

    private void rechazar(
        User autenticado,
        int pagina,
        int tamanio,
        HttpStatus esperado
    ) {

        ApiException error =
            assertThrows(
                ApiException.class,
                () -> servicio.listar(
                    autenticado,
                    pagina,
                    tamanio
                )
            );

        assertEquals(
            esperado,
            error.getStatus()
        );

        verifyNoInteractions(
            partidos,
            listado
        );
    }

    @Test
    void devuelveTodosLosEstados() {

        devolver(List.of(

            partido(
                5L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,20)
            ),

            partido(
                4L,
                EstadoPartido.COMPLETO,
                LocalDate.of(2026,12,19)
            ),

            partido(
                3L,
                EstadoPartido.EN_CURSO,
                LocalDate.of(2026,12,18)
            ),

            partido(
                2L,
                EstadoPartido.FINALIZADO,
                LocalDate.of(2026,12,17)
            ),

            partido(
                1L,
                EstadoPartido.CANCELADO,
                LocalDate.of(2026,12,16)
            )
        ));

        var respuesta =
            servicio.listar(usuario,0,20);

        assertEquals(
            5L,
            respuesta.totalElementos()
        );

        assertEquals(
            List.of(
                EstadoPartido.ABIERTO,
                EstadoPartido.COMPLETO,
                EstadoPartido.EN_CURSO,
                EstadoPartido.FINALIZADO,
                EstadoPartido.CANCELADO
            ),

            respuesta.contenido()
                .stream()
                .map(p -> p.estado())
                .toList()
        );
    }

    @Test
    void incluyePartidosAntiguos() {

        devolver(List.of(
            partido(
                1L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2020,1,1)
            )
        ));

        var respuesta =
            servicio.listar(usuario,0,20);

        assertEquals(
            1,
            respuesta.contenido().size()
        );

        assertEquals(
            LocalDate.of(2020,1,1),
            respuesta.contenido().get(0).fecha()
        );
    }

    @Test
    void utilizaIdentidadDelUsuarioAutenticado() {

        devolver(List.of());

        servicio.listar(usuario,0,20);

        verify(usuarios)
            .findById(1L);

        verify(partidos)
            .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                1L,
                PageRequest.of(0,20)
            );

        verifyNoMoreInteractions(partidos);
    }

    @Test
    void calculaCuposDisponibles() {

        devolver(List.of(
            partido(
                1L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,20)
            )
        ));

        when(listado.contarAceptados(
            List.of(1L)
        )).thenReturn(
            List.<Object[]>of(
                new Object[]{1L,3L}
            )
        );

        var respuesta =
            servicio.listar(usuario,0,20);

        var registro =
            respuesta.contenido().get(0);

        assertEquals(
            3L,
            registro.jugadoresAceptados()
        );

        assertEquals(
            7L,
            registro.cuposDisponibles()
        );
    }

    @Test
    void permitePartidoSinParticipantes() {

        devolver(List.of(
            partido(
                1L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,20)
            )
        ));

        when(listado.contarAceptados(
            List.of(1L)
        )).thenReturn(List.of());

        var registro =
            servicio.listar(usuario,0,20)
                .contenido().get(0);

        assertEquals(
            0L,
            registro.jugadoresAceptados()
        );

        assertEquals(
            10L,
            registro.cuposDisponibles()
        );
    }

    @Test
    void noDevuelveCuposNegativos() {

        devolver(List.of(
            partido(
                1L,
                EstadoPartido.COMPLETO,
                LocalDate.of(2026,12,20)
            )
        ));

        when(listado.contarAceptados(
            List.of(1L)
        )).thenReturn(
            List.<Object[]>of(
                new Object[]{1L,11L}
            )
        );

        var registro =
            servicio.listar(usuario,0,20)
                .contenido().get(0);

        assertEquals(
            0L,
            registro.cuposDisponibles()
        );
    }

    @Test
    void agrupaParticipantesEnUnaConsulta() {

        devolver(List.of(

            partido(
                2L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,21)
            ),

            partido(
                1L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,20)
            )
        ));

        when(listado.contarAceptados(
            List.of(2L,1L)
        )).thenReturn(
            List.of(
                new Object[]{1L,2L},
                new Object[]{2L,4L}
            )
        );

        var registros =
            servicio.listar(usuario,0,20)
                .contenido();

        assertEquals(
            4L,
            registros.get(0).jugadoresAceptados()
        );

        assertEquals(
            2L,
            registros.get(1).jugadoresAceptados()
        );

        verify(listado,times(1))
            .contarAceptados(
                List.of(2L,1L)
            );

        verifyNoMoreInteractions(listado);
    }

    @Test
    void listadoVacioNoConsultaParticipantes() {

        devolver(List.of());

        var respuesta =
            servicio.listar(usuario,0,20);

        assertTrue(
            respuesta.contenido().isEmpty()
        );

        assertEquals(
            0L,
            respuesta.totalElementos()
        );

        verifyNoInteractions(listado);
    }

    @Test
    void conservaMetadatosDePaginacion() {

        var registro = partido(
            3L,
            EstadoPartido.ABIERTO,
            LocalDate.of(2026,12,20)
        );

        var paginacion =
            PageRequest.of(1,2);

        when(
            partidos
                .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                    1L,
                    paginacion
                )
        ).thenReturn(
            new PageImpl<>(
                List.of(registro),
                paginacion,
                3L
            )
        );

        var respuesta =
            servicio.listar(usuario,1,2);

        assertEquals(1,respuesta.pagina());

        assertEquals(2,respuesta.tamanio());

        assertEquals(3L,respuesta.totalElementos());

        assertEquals(2,respuesta.totalPaginas());

        assertFalse(respuesta.primera());

        assertTrue(respuesta.ultima());
    }

    @Test
    void permitePaginaPosteriorSinResultados() {

        when(
            partidos
                .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                    1L,
                    PageRequest.of(5,2)
                )
        ).thenReturn(
            new PageImpl<>(
                List.of(),
                PageRequest.of(5,2),
                3L
            )
        );

        var respuesta =
            servicio.listar(usuario,5,2);

        assertTrue(
            respuesta.contenido().isEmpty()
        );

        assertEquals(
            3L,
            respuesta.totalElementos()
        );

        assertEquals(
            5,
            respuesta.pagina()
        );

        verifyNoInteractions(listado);
    }

    @Test
    void permiteTamanioMaximo() {

        when(
            partidos
                .findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
                    1L,
                    PageRequest.of(0,50)
                )
        ).thenReturn(
            Page.empty(
                PageRequest.of(0,50)
            )
        );

        assertEquals(
            50,
            servicio.listar(usuario,0,50)
                .tamanio()
        );
    }

    @Test
    void conservaDatosDelPartido() {

        devolver(List.of(
            partido(
                10L,
                EstadoPartido.ABIERTO,
                LocalDate.of(2026,12,20)
            )
        ));

        var respuesta =
            servicio.listar(usuario,0,20)
                .contenido().get(0);

        assertEquals(10L,respuesta.id());

        assertEquals(
            "Partido de prueba 10",
            respuesta.titulo()
        );

        assertEquals(
            ModalidadPartido.FUTBOL_5,
            respuesta.modalidad()
        );

        assertEquals(
            LocalTime.of(20,0),
            respuesta.horaInicio()
        );

        assertEquals(
            LocalTime.of(21,0),
            respuesta.horaFin()
        );

        assertEquals(
            1L,
            respuesta.organizadorId()
        );

        assertEquals(
            "Concordia",
            respuesta.ciudad()
        );

        assertEquals(
            new BigDecimal("3500.00"),
            respuesta.precioPorJugador()
        );

        assertFalse(
            respuesta.vinculadoAReserva()
        );
    }

    @Test
    void rechazaUsuarioNoAutenticado() {

        rechazar(
            null,
            0,20,
            HttpStatus.UNAUTHORIZED
        );
    }

    @Test
    void rechazaUsuarioSinIdentidad() {

        User sinId = mock(User.class);

        when(sinId.getId())
            .thenReturn((Long) null);

        rechazar(
            sinId,
            0,20,
            HttpStatus.UNAUTHORIZED
        );
    }

    @Test
    void rechazaUsuarioSuspendido() {

        when(usuario.isEnabled())
            .thenReturn(false);

        rechazar(
            usuario,
            0,20,
            HttpStatus.FORBIDDEN
        );
    }

    @Test
    void rechazaUsuarioInexistenteEnBase() {

        when(usuarios.findById(1L))
            .thenReturn(Optional.empty());

        rechazar(
            usuario,
            0,20,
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
            usuario,
            0,20,
            HttpStatus.FORBIDDEN
        );
    }

    @Test
    void rechazaPaginaNegativa() {

        rechazar(
            usuario,
            -1,20,
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaPaginaExcesiva() {

        rechazar(
            usuario,
            10001,20,
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaTamanioCero() {

        rechazar(
            usuario,
            0,0,
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaTamanioExcesivo() {

        rechazar(
            usuario,
            0,51,
            HttpStatus.BAD_REQUEST
        );
    }

    @Test
    void rechazaUsuarioConIdCero() {

        User invalido = mock(User.class);

        when(invalido.getId())
            .thenReturn(0L);

        when(invalido.isEnabled())
            .thenReturn(true);

        rechazar(
            invalido,
            0,20,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(usuarios);
    }

    @Test
    void rechazaUsuarioConIdNegativo() {

        User invalido = mock(User.class);

        when(invalido.getId())
            .thenReturn(-1L);

        when(invalido.isEnabled())
            .thenReturn(true);

        rechazar(
            invalido,
            0,20,
            HttpStatus.UNAUTHORIZED
        );

        verifyNoInteractions(usuarios);
    }

}
