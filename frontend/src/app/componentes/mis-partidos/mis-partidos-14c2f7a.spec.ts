import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { CanchaService } from '../../services/cancha.service';
import { environment } from '../../../environments/environment';
import type { PartidoListado } from '../../models/partido';
import type { PartidoAdministracion } from '../../services/partido.service';
import { MisPartidosComponent } from './mis-partidos.component';

describe('Mis partidos 14C2F7A', () => {
  const url = environment.apiUrl + '/partidos';
  const usuario: Usuario = {id: 2, name: 'Organizador', email: 'org@example.invalid', role: 'usuario'};
  const base: PartidoListado = {
    id: 10, titulo: 'Fútbol del jueves', modalidad: 'FUTBOL_5', descripcion: null,
    estado: 'ABIERTO', tipoInscripcion: 'APROBACION', fecha: '2026-12-24',
    horaInicio: '18:00:00', horaFin: '19:00:00', ciudadId: 1, ciudad: 'Concordia',
    provincia: 'Entre Ríos', ubicacion: 'Sede de prueba', organizadorId: 2,
    organizadorNombre: 'Organizador', cuposTotales: 3, jugadoresAceptados: 2,
    cuposDisponibles: 1, precioPorJugador: null, vinculadoAReserva: false
  };
  let f: ComponentFixture<MisPartidosComponent>, c: MisPartidosComponent;
  let http: HttpTestingController, sesion: BehaviorSubject<Usuario | null>, hora: string;
  function datos(version = 1, cambios: Partial<PartidoListado> = {}): PartidoAdministracion {
    return {partido: {...base, ...cambios}, version, puedeEditar: false, puedeCancelar: false, motivoNoEditable: null};
  }
  const iniciado = () => datos(2, {estado: 'EN_CURSO'});
  const cerrado = () => datos(3, {estado: 'FINALIZADO'});
  function lectura() { return http.expectOne({method:'GET', url:url + '/10/administracion'}); }
  function abrir(d = datos()) {
    c.abrirDetalle(10);
    lectura().flush(d);
    f.detectChanges();
  }
  function boton(selector: string): HTMLButtonElement {
    f.detectChanges();
    return f.nativeElement.querySelector('.' + selector);
  }
  function preparar() {
    boton('abrir-ciclo').click();
    f.detectChanges();
    expect(boton('confirmar-ciclo').disabled).toBeTrue();
    const check: HTMLInputElement = f.nativeElement.querySelector('.ciclo input');
    check.checked = true;
    check.dispatchEvent(new Event('change', {bubbles:true}));
    f.detectChanges();
    expect(boton('confirmar-ciclo').disabled).toBeFalse();
  }
  function enviar(accion = 'iniciar', version = 1) {
    preparar();
    boton('confirmar-ciclo').click();
    const r = http.expectOne({method:'POST', url:url + '/10/' + accion});
    expect(r.request.body).toEqual({version, confirmar:true});
    return r;
  }
  beforeEach(() => {
    hora = '2026-12-24T18:05:00';
    sesion = new BehaviorSubject<Usuario | null>(usuario);
    TestBed.configureTestingModule({imports:[MisPartidosComponent], providers:[
      provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      {provide:AuthService, useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}},
      {provide:CanchaService, useValue:{listarCiudades:()=>of([])}}
    ]});
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(MisPartidosComponent);
    c = f.componentInstance;
    spyOn<any>(c, 'ahoraLocal').and.callFake(() => hora);
    f.detectChanges();
    http.expectOne(r => r.method === 'GET' && r.url === url + '/mis-partidos').flush({
      contenido:[base], pagina:0, tamanio:20, totalElementos:1, totalPaginas:1, primera:true, ultima:true
    });
    f.detectChanges();
  });
  afterEach(() => { f.destroy(); http.verify(); });

  it('recorre inicio y fin con las versiones vigentes, un cupo sin ocupar y consultas posteriores', () => {
    abrir();
    enviar().flush(iniciado());
    expect(boton('abrir-ciclo')).toBeNull();
    lectura().flush(iniciado());
    expect(boton('abrir-ciclo').textContent).toContain('Finalizar partido');
    expect(c.resultado()?.contenido[0].cuposDisponibles).toBe(1);
    expect(f.nativeElement.textContent).toContain('Inscripciones cerradas');
    enviar('finalizar', 2).flush(cerrado());
    lectura().flush(cerrado());
    expect(boton('abrir-ciclo')).toBeNull();
    expect(c.detalle()?.version).toBe(3);
    expect(c.resultado()?.contenido[0].estado).toBe('FINALIZADO');
    expect(f.nativeElement.textContent).toContain('Partido finalizado.');
  });

  it('explica el rechazo de pendientes y permite volver sin enviar', () => {
    abrir();
    boton('abrir-ciclo').click();
    expect(boton('confirmar-ciclo').disabled).toBeTrue();
    expect(f.nativeElement.textContent).toContain('solicitudes pendientes');
    c.confirmarCiclo();
    boton('volver-ciclo').click();
    expect(c.ciclo()).toBeNull();
    http.expectNone(r => r.method === 'POST');
  });

  it('inicia un partido completo exactamente en la hora de inicio', () => {
    hora = '2026-12-24T18:00:00';
    abrir(datos(7, {estado:'COMPLETO', jugadoresAceptados:3, cuposDisponibles:0}));
    enviar('iniciar',7).flush(datos(8,{estado:'EN_CURSO',jugadoresAceptados:3,cuposDisponibles:0}));
    lectura().flush(datos(8,{estado:'EN_CURSO',jugadoresAceptados:3,cuposDisponibles:0}));
    expect(c.detalle()?.partido.cuposDisponibles).toBe(0);
  });

  it('admite finalizar al día siguiente y advierte que el cierre es definitivo', () => {
    hora = '2026-12-25T08:00:00';
    abrir(iniciado());
    preparar();
    expect(f.nativeElement.textContent).toContain('no podrás volver a iniciarlo');
  });

  for (const [nombre, p] of Object.entries<Partial<PartidoListado>>({
    futuro:{horaInicio:'18:06'}, vencido:{horaFin:'18:05:00'}, cancelado:{estado:'CANCELADO'},
    finalizado:{estado:'FINALIZADO'}, vinculado:{vinculadoAReserva:true}, horarioInvalido:{horaInicio:'0'},
    completoInconsistente:{estado:'COMPLETO'}, cursoFuturo:{estado:'EN_CURSO', fecha:'2026-12-25'}
  })) {
    it('no ofrece una acción para ' + nombre, () => {
      abrir(datos(1,p));
      expect(boton('abrir-ciclo')).toBeNull();
      c.prepararCiclo('iniciar'); c.prepararCiclo('finalizar');
      expect(c.ciclo()).toBeNull();
    });
  }

  it('comprueba de nuevo el horario al confirmar', () => {
    abrir(); preparar(); hora = '2026-12-24T19:00:00'; c.confirmarCiclo();
    expect(c.errorCiclo()).toContain('horario');
    http.expectNone(r => r.method === 'POST');
  });

  it('bloquea doble envío, navegación interna, edición y cancelación mientras se guarda', () => {
    abrir({...datos(),puedeEditar:true,puedeCancelar:true});
    const r = enviar();
    c.confirmarCiclo(); c.iniciarEdicion(); c.iniciarCancelacion(); c.cerrarDetalle();
    c.actualizar(); c.salirCiclo();
    expect(c.guardando()).toBeTrue();
    expect(c.borrador()).toBeNull();
    expect(c.cancelacion()).toBeNull();
    expect(c.seleccionado()).toBe(10);
    http.expectNone(()=>true);
    r.flush(iniciado()); lectura().flush(iniciado());
  });

  it('espera a que se verifiquen los participantes y la versión', () => {
    abrir();
    c.actividadParticipantes({partidoId:10, fase:'consultando'});
    expect(boton('abrir-ciclo')).toBeNull();
    c.prepararCiclo('iniciar');
    expect(c.ciclo()).toBeNull();
  });

  for (const status of [400,409,422,500]) {
    it('ante HTTP ' + status + ' requiere consultar y nunca repite el POST', () => {
      abrir(); enviar().flush({message:'privado'}, {status, statusText:'Error'});
      c.confirmarCiclo();
      expect(c.errorCiclo()).toBeTruthy();
      expect(c.errorCiclo()).not.toContain('privado');
      expect(c.cuposInciertos().has(10)).toBeTrue();
      boton('consultar-ciclo').click();
      lectura().flush(iniciado());
      expect(c.accionDisponible()).toBe('finalizar');
      expect(c.cuposInciertos().has(10)).toBeFalse();
    });
  }
  it('distingue una interrupción de red de un éxito', () => {
    abrir(); enviar().error(new ProgressEvent('error'));
    expect(c.errorCiclo()).toContain('No sabemos');
    expect(c.avisoCiclo()).toBe('');
  });

  for (const status of [401,403,404]) {
    it('retira los datos privados ante HTTP ' + status, () => {
      abrir(); enviar().flush(null,{status,statusText:'Error'});
      expect(c.detalle()).toBeNull();
      expect(c.resultado()).toBeNull();
      expect(c.error()).toBeTruthy();
    });
  }
  for (const [nombre,r] of Object.entries({
    cupo:datos(2,{estado:'EN_CURSO',cuposDisponibles:0}), version:datos(1,{estado:'EN_CURSO'}),
    actor:datos(2,{estado:'EN_CURSO',organizadorId:1}), estado:cerrado(),
    permisos:{...iniciado(),puedeCancelar:true}, id:datos(2,{estado:'EN_CURSO',id:11})
  })) {
    it('descarta el éxito si no coincide ' + nombre, () => {
      abrir(); enviar().flush(r);
      expect(c.errorCiclo()).toContain('verificar');
      expect(c.avisoCiclo()).toBe('');
      expect(c.resultado()?.contenido[0].estado).toBe('ABIERTO');
      expect(boton('confirmar-ciclo')).toBeNull();
    });
  }
  it('rechaza una lectura anterior al inicio confirmado', () => {
    abrir(); enviar().flush(iniciado()); lectura().flush(datos());
    expect(c.administracionLista()).toBeFalse();
    expect(c.accionDisponible()).toBeNull();
    expect(c.detalle()?.version).toBe(2);
  });
  it('cancela la suscripción pendiente y borra el detalle al salir de la cuenta', () => {
    abrir(); const r = enviar(); sesion.next(null);
    expect(r.cancelled).toBeTrue();
    expect(c.ciclo()).toBeNull();
    expect(c.detalle()).toBeNull();
    expect(c.guardando()).toBeFalse();
    expect(c.resultado()).toBeNull();
  });
  it('bloquea un GET de la misma versión que contradice el resultado guardado', () => {
    abrir(); enviar().flush(iniciado()); lectura().flush(datos(2));
    expect(c.administracionLista()).toBeFalse();
    expect(c.accionDisponible()).toBeNull();
    expect(c.detalle()?.partido.estado).toBe('EN_CURSO');
    c.sincronizarAdministracion(); lectura().flush(iniciado());
    expect(c.accionDisponible()).toBe('finalizar');
  });

  it('bloquea la finalización si queda pendiente verificar los permisos', () => {
    abrir(); enviar().flush(iniciado()); lectura().flush(null,{status:500,statusText:'Error'});
    expect(c.errorSincronizacion()).toBeTruthy();
    c.prepararCiclo('finalizar');
    expect(c.ciclo()).toBeNull();
    c.sincronizarAdministracion(); lectura().flush(iniciado());
    expect(c.accionDisponible()).toBe('finalizar');
  });
});
