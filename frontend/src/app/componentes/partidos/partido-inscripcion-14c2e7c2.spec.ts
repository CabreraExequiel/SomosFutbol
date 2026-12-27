import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type { MiInscripcionPartidoResponse } from '../../services/mi-inscripcion-partido.service';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';

describe('PartidoInscripcionComponent 14C2E7C2', () => {
  let fixture: ComponentFixture<PartidoInscripcionComponent>;
  let componente: PartidoInscripcionComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario | null>;
  const usuario: Usuario = { id: 2, name: 'Jugador', email: 'jugador@example.invalid', role: 'usuario' };
  const url = `${environment.apiUrl}/partidos/10`;
  const base: MiInscripcionPartidoResponse = {
    partidoId: 10, usuarioId: 2, participanteId: null, estado: null, posicionPreferida: null,
    organizador: false, estadoPartido: 'ABIERTO', tipoInscripcion: 'DIRECTA',
    cuposTotales: 4, jugadoresAceptados: 1, cuposDisponibles: 3, version: 5,
    puedeInscribirse: true, puedeRetirarse: false
  };
  function estado(cambios: Partial<MiInscripcionPartidoResponse> = {}): void {
    componente.consultar();
    http.expectOne(`${url}/mi-inscripcion`).flush({ ...base, ...cambios });
    fixture.detectChanges();
  }
  function boton(): HTMLButtonElement | null {
    return fixture.nativeElement.querySelector('.enviar-inscripcion');
  }
  function post() {
    return http.expectOne(r => r.url === `${url}/inscripcion` && r.method === 'POST');
  }
  function respuestaPost(tipo: 'ACEPTADO' | 'PENDIENTE' = 'ACEPTADO') {
    return {
      participanteId: 12, partidoId: 10, estado: tipo, posicionPreferida: 'DEFENSOR',
      estadoPartido: 'ABIERTO', jugadoresAceptados: tipo === 'ACEPTADO' ? 2 : 1,
      cuposDisponibles: tipo === 'ACEPTADO' ? 2 : 3, version: 6, reinscripcion: false
    };
  }
  beforeEach(() => {
    sesion = new BehaviorSubject<Usuario | null>(usuario);
    TestBed.configureTestingModule({
      imports: [PartidoInscripcionComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { usuario$: sesion.asObservable(), getUsuario: () => sesion.value } }
      ]
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PartidoInscripcionComponent);
    componente = fixture.componentInstance;
    fixture.componentRef.setInput('partidoId', 10);
    fixture.detectChanges();
  });
  afterEach(() => { http.verify(); fixture.destroy(); });

  it('no consulta automaticamente ni habilita el POST sin estado propio', () => {
    http.expectNone(r => r.url.startsWith(url));
    expect(boton()).toBeNull();
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
  });
  it('consulta GET sin identificador de usuario ni cuerpo', () => {
    componente.consultar();
    const req = http.expectOne(`${url}/mi-inscripcion`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.keys()).toEqual([]);
    expect(req.request.body).toBeNull();
    req.flush(base);
    fixture.detectChanges();
    expect(boton()?.textContent).toContain('Inscribirme');
  });
  it('presenta solicitud de participacion para partidos con aprobacion', () => {
    estado({ tipoInscripcion: 'APROBACION' });
    expect(boton()?.textContent).toContain('Solicitar participación');
  });
  it('envia exclusivamente la posicion elegida', () => {
    estado();
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('select');
    select.value = 'DEFENSOR';
    select.dispatchEvent(new Event('change'));
    boton()?.click();
    const req = post();
    expect(req.request.body).toEqual({ posicionPreferida: 'DEFENSOR' });
    req.flush({}, { status: 409, statusText: 'Conflict' });
  });
  it('bloquea doble envio incluso antes de actualizar el DOM', () => {
    estado();
    const posicion = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    posicion.value = 'DEFENSOR';
    posicion.dispatchEvent(new Event('change'));
    componente.inscribir();
    componente.inscribir();
    const peticiones = http.match({ method: 'POST', url: `${url}/inscripcion` });
    expect(peticiones.length).toBe(1);
    expect(componente.ocupado()).toBe('envio');
    expect(componente.estado()).toBeNull();
    const req = peticiones[0];
    expect(req.cancelled).toBeFalse();
    expect(req.request.body).toEqual({ posicionPreferida: 'DEFENSOR' });
    req.flush(respuestaPost(), { status: 201, statusText: 'Created' });
    expect(componente.ocupado()).toBe('consulta');
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
    http.expectOne({ method: 'GET', url: `${url}/mi-inscripcion` }).flush({
      ...base, participanteId: 12, estado: 'ACEPTADO', posicionPreferida: 'DEFENSOR',
      version: 6, jugadoresAceptados: 2, cuposDisponibles: 2,
      puedeInscribirse: false, puedeRetirarse: true
    });
    fixture.detectChanges();
    expect(componente.error()).toBe('');
    expect(componente.ocupado()).toBeNull();
    expect(componente.estado()?.estado).toBe('ACEPTADO');
    expect(componente.estado()?.version).toBe(6);
    expect(boton()).toBeNull();
    http.expectNone(`${url}/inscripcion`);
  });
  it('reconsulta tras exito y actualiza estado y cupos sin anticipar permisos', () => {
    const emit = spyOn(componente.resumen, 'emit');
    estado();
    componente.inscribir();
    post().flush(respuestaPost());
    expect(componente.estado()).toBeNull();
    expect(componente.ocupado()).toBe('consulta');
    const dato = { ...base, participanteId: 12, estado: 'ACEPTADO', posicionPreferida: 'DEFENSOR',
      version: 6, jugadoresAceptados: 2, cuposDisponibles: 2, puedeInscribirse: false, puedeRetirarse: true };
    http.expectOne(`${url}/mi-inscripcion`).flush(dato);
    fixture.detectChanges();
    expect(componente.estado()?.estado).toBe('ACEPTADO');
    expect(boton()).toBeNull();
    expect(emit).toHaveBeenCalledWith({ partidoId: 10, estadoPartido: 'ABIERTO', tipoInscripcion: 'DIRECTA',
      cuposTotales: 4, jugadoresAceptados: 2, cuposDisponibles: 2 });
  });
  it('muestra solicitud pendiente despues de aprobacion requerida', () => {
    estado({ tipoInscripcion:'APROBACION' });
    componente.inscribir();
    post().flush(respuestaPost('PENDIENTE'));
    http.expectOne(`${url}/mi-inscripcion`).flush({ ...base, tipoInscripcion:'APROBACION',
      participanteId: 12, estado: 'PENDIENTE', posicionPreferida:'DEFENSOR',
      version: 6, puedeInscribirse:false, puedeRetirarse:true });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Solicitud pendiente');
    expect(boton()).toBeNull();
  });
  it('no permite inscribir si el servidor no da permiso', () => {
    estado({ puedeInscribirse: false });
    expect(boton()).toBeNull();
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
  });
  it('no ofrece inscripcion al organizador aun con permiso contradictorio', () => {
    estado({ organizador: true, participanteId: 33, estado:'ACEPTADO' });
    expect(boton()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Sos el organizador');
  });
  it('no ofrece inscripcion en partido completo', () => {
    estado({ estadoPartido: 'COMPLETO', jugadoresAceptados: 4, cuposDisponibles: 0 });
    expect(boton()).toBeNull();
  });
  it('muestra rechazo y no permite reinscripcion', () => {
    estado({ participanteId: 33, estado:'RECHAZADO', puedeInscribirse:false });
    expect(fixture.nativeElement.textContent).toContain('Solicitud rechazada');
    expect(boton()).toBeNull();
  });
  it('muestra expulsion y no permite reinscripcion', () => {
    estado({ participanteId: 33, estado:'EXPULSADO', puedeInscribirse:false });
    expect(fixture.nativeElement.textContent).toContain('Participación finalizada');
    expect(boton()).toBeNull();
  });
  it('permite reinscripcion tras retiro solo si el servidor la habilita', () => {
    estado({ participanteId: 33, estado:'RETIRADO', posicionPreferida:'ARQUERO' });
    expect(boton()).not.toBeNull();
    componente.inscribir();
    const req = post();
    expect(req.request.body).toEqual({ posicionPreferida: 'ARQUERO' });
    req.flush({}, { status: 409, statusText: 'Conflict' });
  });
  it('descarta una consulta de un usuario diferente', () => {
    estado({ usuarioId: 99 });
    expect(componente.estado()).toBeNull();
    expect(boton()).toBeNull();
    expect(componente.error()).toContain('verificar');
  });
  it('descarta una consulta de otro partido', () => {
    estado({ partidoId: 11 });
    expect(componente.estado()).toBeNull();
    expect(boton()).toBeNull();
  });
  it('no reutiliza un permiso anterior cuando el GET falla con 401', () => {
    estado();
    componente.consultar();
    http.expectOne(`${url}/mi-inscripcion`).flush({}, { status:401, statusText:'Unauthorized' });
    fixture.detectChanges();
    expect(componente.estado()).toBeNull();
    expect(boton()).toBeNull();
    expect(componente.error()).toContain('sesión');
  });
  it('ante 409 invalida el estado y no reintenta escritura', () => {
    estado();
    componente.inscribir();
    post().flush({}, { status:409, statusText:'Conflict' });
    fixture.detectChanges();
    expect(boton()).toBeNull();
    expect(componente.error()).toContain('cambió');
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
    estado({ puedeInscribirse:false });
    expect(boton()).toBeNull();
  });
  it('ante resultado incierto no vuelve a enviar automaticamente', () => {
    estado();
    componente.inscribir();
    post().error(new ProgressEvent('error'));
    expect(componente.error()).toContain('confirmar el resultado');
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
    expect(componente.estado()).toBeNull();
  });
  it('si falla la consulta posterior al exito no permite duplicar el POST', () => {
    estado();
    componente.inscribir();
    post().flush(respuestaPost());
    http.expectOne(`${url}/mi-inscripcion`).flush({}, { status:500, statusText:'Error' });
    expect(componente.mensaje()).toContain('Inscripción registrada');
    expect(componente.estado()).toBeNull();
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
  });
  it('al cambiar de usuario invalida permisos y cancela consulta pendiente', () => {
    estado();
    componente.consultar();
    const req = http.expectOne(`${url}/mi-inscripcion`);
    sesion.next({ ...usuario, id: 3 });
    expect(req.cancelled).toBeTrue();
    fixture.detectChanges();
    expect(componente.estado()).toBeNull();
    expect(boton()).toBeNull();
    componente.inscribir();
    http.expectNone(`${url}/inscripcion`);
  });
});
