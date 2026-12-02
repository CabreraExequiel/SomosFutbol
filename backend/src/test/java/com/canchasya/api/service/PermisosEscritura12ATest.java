package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Etapa 12A: regresiones de autorización de escritura con repositorios simulados.
 * No levanta Spring Boot, no abre conexiones ni modifica MySQL.
 * Las pruebas de CanchaService y DisponibilidadService verifican la delegación
 * al ComplejoOperacionGuard; su implementación requiere una auditoría separada.
 */
class PermisosEscritura12ATest {
    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private PagoRepository pagos;
    private NotificacionService notificaciones;
    private BitacoraService bitacora;
    private ReservaService reservaService;

    private User jugadorA;
    private User jugadorB;
    private User duenoA;
    private User duenoB;
    private Cancha canchaA;
    private Reserva reservaA;

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"),
            ZoneId.of("America/Argentina/Buenos_Aires"));

    @BeforeEach
    void preparar() {
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        pagos = mock(PagoRepository.class);
        notificaciones = mock(NotificacionService.class);
        bitacora = mock(BitacoraService.class);
        reservaService = new ReservaService(
                reservas, canchas, mock(UserRepository.class), pagos, notificaciones,
                mock(DisponibilidadService.class), clock, mock(MercadoPagoCuentaService.class),
                bitacora, mock(PromocionCanchaService.class));
        ReflectionTestUtils.setField(reservaService, "paymentsEnabled", false);

        jugadorA = usuario(101L, Role.USUARIO);
        jugadorB = usuario(102L, Role.USUARIO);
        duenoA = usuario(201L, Role.DUENO);
        duenoB = usuario(202L, Role.DUENO);
        canchaA = new Cancha();
        canchaA.setId(501L);
        canchaA.setDueno(duenoA);
        canchaA.setActiva(true);
        reservaA = new Reserva();
        reservaA.setId(601L);
        reservaA.setUser(jugadorA);
        reservaA.setCancha(canchaA);
        reservaA.setEstado(EstadoReserva.PENDIENTE);
    }

    private static User usuario(Long id, Role role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return user;
    }

    private static void prohibido(Runnable accion, HttpStatus esperado) {
        ApiException error = assertThrows(ApiException.class, accion::run);
        assertEquals(esperado, error.getStatus());
    }

    @Test
    void jugadorAjenoNoPuedeCancelarReservaNiGuardarCambios() {
        when(reservas.findByIdForUpdate(601L)).thenReturn(Optional.of(reservaA));
        prohibido(() -> reservaService.cancelar(601L, jugadorB), HttpStatus.FORBIDDEN);
        assertEquals(EstadoReserva.PENDIENTE, reservaA.getEstado());
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(pagos, notificaciones, bitacora);
    }

    @Test
    void duenoAjenoNoPuedeCancelarReservaNiGuardarCambios() {
        when(reservas.findByIdForUpdate(601L)).thenReturn(Optional.of(reservaA));
        prohibido(() -> reservaService.cancelar(601L, duenoB), HttpStatus.FORBIDDEN);
        assertEquals(EstadoReserva.PENDIENTE, reservaA.getEstado());
        verify(reservas, never()).save(any(Reserva.class));
        verifyNoInteractions(pagos, notificaciones, bitacora);
    }

    @Test
    void terceroNoPuedeConfirmarReservaNiGuardarCambios() {
        when(reservas.findCanchaIdByReservaId(601L))
                .thenReturn(Optional.of(501L));

        when(canchas.findByIdForUpdate(501L))
                .thenReturn(Optional.of(canchaA));

        when(reservas.findByIdForUpdate(601L))
                .thenReturn(Optional.of(reservaA));

        prohibido(
                () -> reservaService.confirmar(601L, jugadorB),
                HttpStatus.FORBIDDEN
        );

        var orden = inOrder(reservas, canchas);

        orden.verify(reservas).findCanchaIdByReservaId(601L);
        orden.verify(canchas).findByIdForUpdate(501L);
        orden.verify(reservas).findByIdForUpdate(601L);

        verifyNoMoreInteractions(canchas);
        verifyNoMoreInteractions(reservas);
        verifyNoInteractions(pagos, notificaciones, bitacora);

        assertEquals(EstadoReserva.PENDIENTE, reservaA.getEstado());
        assertTrue(canchaA.isActiva());
    }

    @Test
    void jugadorDeLaReservaNoPuedeConfirmarla() {
        when(reservas.findCanchaIdByReservaId(601L))
                .thenReturn(Optional.of(501L));

        when(canchas.findByIdForUpdate(501L))
                .thenReturn(Optional.of(canchaA));

        when(reservas.findByIdForUpdate(601L))
                .thenReturn(Optional.of(reservaA));

        prohibido(
                () -> reservaService.confirmar(601L, jugadorA),
                HttpStatus.FORBIDDEN
        );

        var orden = inOrder(reservas, canchas);

        orden.verify(reservas).findCanchaIdByReservaId(601L);
        orden.verify(canchas).findByIdForUpdate(501L);
        orden.verify(reservas).findByIdForUpdate(601L);

        verifyNoMoreInteractions(canchas);
        verifyNoMoreInteractions(reservas);
        verifyNoInteractions(pagos, notificaciones, bitacora);

        assertEquals(EstadoReserva.PENDIENTE, reservaA.getEstado());
        assertTrue(canchaA.isActiva());
    }

    @Test
    void editarCanchaSolicitaVerificacionDePropietarioAntesDeEditar() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        doThrow(new ApiException("Cancha ajena", HttpStatus.FORBIDDEN))
                .when(guard).bloquearCanchaDeDueno(501L, duenoB);
        CanchaRepository repo = mock(CanchaRepository.class);
        CiudadRepository ciudades = mock(CiudadRepository.class);
        CanchaService service = new CanchaService(repo, ciudades,
                mock(HorarioDisponibleRepository.class), mock(ArchivoService.class), bitacora, guard);
        prohibido(() -> service.actualizar(501L, null, duenoB), HttpStatus.FORBIDDEN);
        verify(guard).bloquearCanchaDeDueno(501L, duenoB);
        verifyNoInteractions(repo, ciudades);
    }

    @Test
    void eliminarCanchaAjenaRechazaAntesDeGuardar() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        doThrow(new ApiException("Cancha ajena", HttpStatus.FORBIDDEN))
                .when(guard).bloquearCanchaDeDueno(501L, duenoB);
        CanchaRepository repo = mock(CanchaRepository.class);
        CanchaService service = new CanchaService(repo, mock(CiudadRepository.class),
                mock(HorarioDisponibleRepository.class), mock(ArchivoService.class), bitacora, guard);
        prohibido(() -> service.eliminar(501L, duenoB), HttpStatus.FORBIDDEN);
        verifyNoInteractions(repo, bitacora);
        assertTrue(canchaA.isActiva());
    }

    @Test
    void despublicarCanchaAjenaRechazaAntesDeGuardar() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        doThrow(new ApiException("Cancha ajena", HttpStatus.FORBIDDEN))
                .when(guard).bloquearCanchaDeDueno(501L, duenoB);
        CanchaRepository repo = mock(CanchaRepository.class);
        CanchaService service = new CanchaService(repo, mock(CiudadRepository.class),
                mock(HorarioDisponibleRepository.class), mock(ArchivoService.class), bitacora, guard);
        prohibido(() -> service.publicar(501L, false, duenoB), HttpStatus.FORBIDDEN);
        verifyNoInteractions(repo, bitacora);
        assertTrue(canchaA.isActiva());
    }

    @Test
    void jugadorNoPuedeCrearCanchas() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        CanchaRepository repo = mock(CanchaRepository.class);
        CanchaService service = new CanchaService(repo, mock(CiudadRepository.class),
                mock(HorarioDisponibleRepository.class), mock(ArchivoService.class), bitacora, guard);
        prohibido(() -> service.crear(null, jugadorA), HttpStatus.FORBIDDEN);
        verifyNoInteractions(repo, guard, bitacora);
    }

    @Test
    void reemplazarHorariosAjenosNoEscribeHorarios() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        doThrow(new ApiException("Cancha ajena", HttpStatus.FORBIDDEN))
                .when(guard).bloquearCanchaDeDueno(501L, duenoB);
        HorarioDisponibleRepository horarios = mock(HorarioDisponibleRepository.class);
        BloqueoCanchaRepository bloqueos = mock(BloqueoCanchaRepository.class);
        DisponibilidadService service = new DisponibilidadService(horarios, bloqueos, canchas,
                reservas, clock, guard);
        prohibido(() -> service.reemplazar(501L, null, duenoB), HttpStatus.FORBIDDEN);
        verifyNoInteractions(horarios, bloqueos, canchas, reservas);
    }

    @Test
    void desbloquearCanchaAjenaNoEliminaBloqueo() {
        ComplejoOperacionGuard guard = mock(ComplejoOperacionGuard.class);
        doThrow(new ApiException("Cancha ajena", HttpStatus.FORBIDDEN))
                .when(guard).bloquearCanchaDeDueno(501L, duenoB);
        BloqueoCanchaRepository bloqueos = mock(BloqueoCanchaRepository.class);
        DisponibilidadService service = new DisponibilidadService(
                mock(HorarioDisponibleRepository.class), bloqueos, canchas, reservas, clock, guard);
        prohibido(() -> service.desbloquear(501L, 801L, duenoB), HttpStatus.FORBIDDEN);
        verifyNoInteractions(bloqueos);
    }

    @Test
    void marcarNotificacionAjenaNoLaActualiza() {
        NotificacionRepository repo = mock(NotificacionRepository.class);
        when(repo.findByIdAndUserId(901L, jugadorB.getId())).thenReturn(Optional.empty());
        NotificacionService service = new NotificacionService(repo);
        prohibido(() -> service.marcarLeida(901L, jugadorB), HttpStatus.NOT_FOUND);
        verify(repo, never()).save(any(Notificacion.class));
    }

    @Test
    void eliminarNotificacionAjenaNoEliminaNada() {
        NotificacionRepository repo = mock(NotificacionRepository.class);
        when(repo.findByIdAndUserId(901L, jugadorB.getId())).thenReturn(Optional.empty());
        NotificacionService service = new NotificacionService(repo);
        prohibido(() -> service.eliminar(901L, jugadorB), HttpStatus.NOT_FOUND);
        verify(repo, never()).delete(any(Notificacion.class));
    }

    @Test
    void aceptarAmistadQueNoRecibiNoPuedeModificarSuEstado() {
        AmistadRepository repo = mock(AmistadRepository.class);
        Amistad solicitud = new Amistad();
        solicitud.setId(1001L);
        solicitud.setDestinatario(jugadorA);
        solicitud.setEstado(EstadoAmistad.PENDIENTE);
        when(repo.findById(1001L)).thenReturn(Optional.of(solicitud));
        AmistadService service = new AmistadService(repo, mock(UserRepository.class), notificaciones);
        prohibido(() -> service.aceptar(1001L, jugadorB), HttpStatus.FORBIDDEN);
        assertEquals(EstadoAmistad.PENDIENTE, solicitud.getEstado());
        verify(repo, never()).save(any(Amistad.class));
        verifyNoInteractions(notificaciones);
    }

    @Test
    void rechazarAmistadQueNoRecibiNoPuedeModificarSuEstado() {
        AmistadRepository repo = mock(AmistadRepository.class);
        Amistad solicitud = new Amistad();
        solicitud.setId(1001L);
        solicitud.setDestinatario(jugadorA);
        solicitud.setEstado(EstadoAmistad.PENDIENTE);
        when(repo.findById(1001L)).thenReturn(Optional.of(solicitud));
        AmistadService service = new AmistadService(repo, mock(UserRepository.class), notificaciones);
        prohibido(() -> service.rechazar(1001L, jugadorB), HttpStatus.FORBIDDEN);
        assertEquals(EstadoAmistad.PENDIENTE, solicitud.getEstado());
        verify(repo, never()).save(any(Amistad.class));
        verifyNoInteractions(notificaciones);
    }

    @Test
    void eliminarPublicacionAjenaNoBorraPublicacionNiVideo() {
        PublicacionRepository repo = mock(PublicacionRepository.class);
        Publicacion post = new Publicacion();
        post.setId(1101L);
        post.setUser(jugadorA);
        when(repo.findById(1101L)).thenReturn(Optional.of(post));
        VideoStorageService videos = mock(VideoStorageService.class);
        PublicacionService service = new PublicacionService(
                repo, mock(ComentarioRepository.class), mock(LikeRepository.class),
                mock(UserRepository.class), mock(AmistadService.class),
                mock(AmistadRepository.class), notificaciones, videos);
        prohibido(() -> service.eliminar(1101L, jugadorB), HttpStatus.FORBIDDEN);
        verify(repo, never()).delete(any(Publicacion.class));
        verifyNoInteractions(videos, notificaciones);
    }
}
