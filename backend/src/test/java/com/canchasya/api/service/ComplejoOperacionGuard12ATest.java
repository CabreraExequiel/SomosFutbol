package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Etapa 12A: comprobaciones unitarias del guard real de propiedad de canchas.
 * Todo usa mocks: no arranca Spring Boot ni accede a MySQL.
 * Las anotaciones @Transactional de los servicios llamadores se auditan por separado.
 */
class ComplejoOperacionGuard12ATest {
    private static final Long CANCHA_ID = 501L;
    private static final Long DUENO_ID = 201L;
    private CanchaRepository canchas;
    private UserRepository usuarios;
    private ComplejoOperacionGuard guard;

    @BeforeEach
    void preparar() {
        canchas = mock(CanchaRepository.class);
        usuarios = mock(UserRepository.class);
        guard = new ComplejoOperacionGuard(canchas, usuarios);
    }

    private User usuarioConId(Long id) {
        User usuario = mock(User.class);
        when(usuario.getId()).thenReturn(id);
        return usuario;
    }

    private void propiedadDeCancha(Long idDueno) {
        when(canchas.findDuenoIdByCanchaId(CANCHA_ID)).thenReturn(Optional.of(idDueno));
    }

    private static ApiException fallaConEstado(HttpStatus esperado, org.junit.jupiter.api.function.Executable accion) {
        ApiException error = assertThrows(ApiException.class, accion);
        assertEquals(esperado, error.getStatus());
        return error;
    }

    @Test
    void bloquearDuenoDevuelveUsuarioHabilitado() {
        User dueno = mock(User.class);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(dueno));
        assertSame(dueno, guard.bloquearDueno(DUENO_ID));
        verify(usuarios).findByIdForUpdate(DUENO_ID);
        verify(dueno).isComplejoSuspendido();
    }

    @Test
    void bloquearDuenoInexistenteDevuelve404() {
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.empty());
        fallaConEstado(HttpStatus.NOT_FOUND, () -> guard.bloquearDueno(DUENO_ID));
        verifyNoInteractions(canchas);
    }

    @Test
    void bloquearDuenoSuspendidoDevuelve409() {
        User dueno = mock(User.class);
        when(dueno.isComplejoSuspendido()).thenReturn(true);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(dueno));
        fallaConEstado(HttpStatus.CONFLICT, () -> guard.bloquearDueno(DUENO_ID));
        verifyNoInteractions(canchas);
    }

    @Test
    void canchaInexistenteDevuelve404SinBloquearDueno() {
        when(canchas.findDuenoIdByCanchaId(CANCHA_ID)).thenReturn(Optional.empty());
        fallaConEstado(HttpStatus.NOT_FOUND,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, mock(User.class)));
        verifyNoInteractions(usuarios);
        verify(canchas, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void duenoAjenoDevuelve403SinTomarBloqueos() {
        propiedadDeCancha(DUENO_ID);
        User actorAjeno = usuarioConId(202L);
        fallaConEstado(HttpStatus.FORBIDDEN,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, actorAjeno));
        verifyNoInteractions(usuarios);
        verify(canchas, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void actorSinIdDevuelve403SinTomarBloqueos() {
        propiedadDeCancha(DUENO_ID);
        User actorSinId = mock(User.class);
        fallaConEstado(HttpStatus.FORBIDDEN,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, actorSinId));
        verifyNoInteractions(usuarios);
        verify(canchas, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void duenoDesapareceAntesDelBloqueoDevuelve404() {
        propiedadDeCancha(DUENO_ID);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.empty());
        fallaConEstado(HttpStatus.NOT_FOUND,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, usuarioConId(DUENO_ID)));
        verify(canchas, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void duenoSuspendidoImpideBloquearCancha() {
        propiedadDeCancha(DUENO_ID);
        User dueno = mock(User.class);
        when(dueno.isComplejoSuspendido()).thenReturn(true);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(dueno));
        fallaConEstado(HttpStatus.CONFLICT,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, usuarioConId(DUENO_ID)));
        verify(canchas, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void canchaDesapareceDespuesDelBloqueoDeDuenoDevuelve404() {
        propiedadDeCancha(DUENO_ID);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(mock(User.class)));
        when(canchas.findByIdForUpdate(CANCHA_ID)).thenReturn(Optional.empty());
        fallaConEstado(HttpStatus.NOT_FOUND,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, usuarioConId(DUENO_ID)));
    }

    @Test
    void cambioDePropietarioDuranteBloqueoDevuelve409() {
        propiedadDeCancha(DUENO_ID);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(mock(User.class)));
        Cancha cancha = mock(Cancha.class);
        User nuevoDueno = usuarioConId(202L);
        when(cancha.getDueno()).thenReturn(nuevoDueno);
        when(canchas.findByIdForUpdate(CANCHA_ID)).thenReturn(Optional.of(cancha));
        fallaConEstado(HttpStatus.CONFLICT,
                () -> guard.bloquearCanchaDeDueno(CANCHA_ID, usuarioConId(DUENO_ID)));
    }

    @Test
    void canchaPropiaHabilitadaDevuelveCanchaYRespetaOrdenDeBloqueos() {
        propiedadDeCancha(DUENO_ID);
        User dueno = usuarioConId(DUENO_ID);
        when(usuarios.findByIdForUpdate(DUENO_ID)).thenReturn(Optional.of(dueno));
        Cancha cancha = mock(Cancha.class);
        when(cancha.getDueno()).thenReturn(dueno);
        when(canchas.findByIdForUpdate(CANCHA_ID)).thenReturn(Optional.of(cancha));

        Cancha resultado = guard.bloquearCanchaDeDueno(CANCHA_ID, dueno);
        assertSame(cancha, resultado);
        InOrder orden = inOrder(canchas, usuarios);
        orden.verify(canchas).findDuenoIdByCanchaId(CANCHA_ID);
        orden.verify(usuarios).findByIdForUpdate(DUENO_ID);
        orden.verify(canchas).findByIdForUpdate(CANCHA_ID);
    }
}
