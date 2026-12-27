import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type { MiInscripcionPartidoResponse } from '../../services/mi-inscripcion-partido.service';
import type { PartidoInscripcionResponse, PartidoParticipanteGestionResponse } from '../../models/partido-participante';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';

describe('PartidoInscripcionComponent errores y versiones 14C2E7H', () => {
  let fixture: ComponentFixture<PartidoInscripcionComponent>;
  let componente: PartidoInscripcionComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario | null>;
  const usuario: Usuario = {id:2,name:'Jugador',email:'jugador@example.invalid',role:'usuario'};
  const url = `${environment.apiUrl}/partidos/10`;
  const base: MiInscripcionPartidoResponse = {
    partidoId:10, usuarioId:2, participanteId:12, estado:'ACEPTADO', posicionPreferida:'DEFENSOR',
    organizador:false, estadoPartido:'ABIERTO', tipoInscripcion:'DIRECTA', cuposTotales:4,
    jugadoresAceptados:2, cuposDisponibles:2, version:5, puedeInscribirse:false, puedeRetirarse:true
  };
  function dato(cambios: Partial<MiInscripcionPartidoResponse> = {}): void {
    componente.consultar();
    lectura().flush({...base,...cambios});
    fixture.detectChanges();
  }
  function lectura() { return http.expectOne({url:`${url}/mi-inscripcion`,method:'GET'}); }
  function inscripcion() {return http.expectOne({url:`${url}/inscripcion`,method:'POST'});}
  function inscripcionValida(cambios: Partial<PartidoInscripcionResponse> = {}): PartidoInscripcionResponse {
    return {partidoId:10,participanteId:12,estado:'ACEPTADO',posicionPreferida:'CUALQUIERA',estadoPartido:'ABIERTO',
      jugadoresAceptados:2,cuposDisponibles:2,version:6,reinscripcion:false,...cambios};
  }
  function sinInscripcion(): void {
    dato({estado:null,participanteId:null,posicionPreferida:null,jugadoresAceptados:1,cuposDisponibles:3,puedeInscribirse:true,puedeRetirarse:false});
  }
  function inscrito(cambios:Partial<MiInscripcionPartidoResponse> = {}):MiInscripcionPartidoResponse {
    return {...base,version:6,posicionPreferida:'CUALQUIERA',...cambios};
  }
  function retiro() {
    const req=http.expectOne({url:`${url}/inscripcion/retirar`,method:'POST'});
    expect(req.request.body).toBeNull();
    expect(req.request.params.keys()).toEqual([]);
    return req;
  }
  function respuesta(cambios: Partial<PartidoParticipanteGestionResponse> = {}): PartidoParticipanteGestionResponse {
    return {partidoId:10,usuarioId:2,participanteId:12,estado:'RETIRADO',posicionPreferida:'DEFENSOR',
      estadoPartido:'ABIERTO',cuposTotales:4,jugadoresAceptados:1,solicitudesPendientes:0,
      cuposDisponibles:3,version:6,...cambios};
  }
  function final(cambios: Partial<MiInscripcionPartidoResponse> = {}) {
    return {...base,estado:'RETIRADO' as const,version:6,jugadoresAceptados:1,cuposDisponibles:3,
      puedeInscribirse:true,puedeRetirarse:false,...cambios};
  }
  function boton(selector: string): HTMLButtonElement {
    fixture.detectChanges(); return fixture.nativeElement.querySelector(selector) as HTMLButtonElement;
  }
  function texto(): string {fixture.detectChanges();return fixture.nativeElement.textContent;}
  function decidir(): void {componente.prepararRetiro();componente.confirmarRetiro();}
  function sinEscritura(): void {http.expectNone(r=>r.method!=='GET');}
  function sinRetiro(): void {
    expect(boton('.retiro-iniciar')).toBeNull();
    decidir();
    expect(componente.confirmacionRetiro()).toBeNull();
    sinEscritura();
  }
  beforeEach(()=>{
    sesion=new BehaviorSubject<Usuario|null>(usuario);
    TestBed.configureTestingModule({imports:[PartidoInscripcionComponent],providers:[
      provideHttpClient(),provideHttpClientTesting(),
      {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}}
    ]});
    http=TestBed.inject(HttpTestingController);
    fixture=TestBed.createComponent(PartidoInscripcionComponent);
    componente=fixture.componentInstance;
    fixture.componentRef.setInput('partidoId',10);
    fixture.detectChanges();
  });
  afterEach(()=>{http.verify();fixture.destroy();});

  it('rechaza GET anterior a la ultima version conocida',()=>{
    dato({version:8});componente.consultar();lectura().flush({...base,version:7});
    expect(componente.estado()).toBeNull();expect(componente.error()).toContain('verificar');sinRetiro();
  });
  it('rechaza estado contradictorio en misma version',()=>{
    dato();componente.consultar();lectura().flush({...base,estado:'RETIRADO',puedeInscribirse:true,puedeRetirarse:false});
    expect(componente.estado()).toBeNull();expect(componente.error()).toContain('verificar');
  });
  it('acepta cambios de permiso sin cambiar estado o version',()=>{
    dato();componente.consultar();lectura().flush({...base,puedeRetirarse:false});
    expect(componente.estado()?.version).toBe(5);expect(boton('.retiro-iniciar')).toBeNull();
  });
  it('una version posterior autoritativa permite cambios reales de estado',()=>{
    dato();componente.consultar();lectura().flush({...base,version:7,estado:'EXPULSADO',puedeRetirarse:false,jugadoresAceptados:1,cuposDisponibles:3});
    expect(componente.estado()?.estado).toBe('EXPULSADO');expect(boton('.retiro-iniciar')).toBeNull();
  });
  it('POST de inscripcion confirmado impide recuperar permisos con GET anterior',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush(inscripcionValida());
    lectura().flush({...base,estado:null,participanteId:null,posicionPreferida:null,jugadoresAceptados:1,cuposDisponibles:3,puedeInscribirse:true,puedeRetirarse:false});
    expect(componente.estado()).toBeNull();expect(componente.mensaje()).toContain('Inscripción registrada');
    expect(componente.error()).toContain('verificar');expect(boton('.enviar-inscripcion')).toBeNull();
    componente.consultar();lectura().flush(inscrito());expect(componente.estado()?.estado).toBe('ACEPTADO');sinEscritura();
  });
  it('GET de misma version que POST pero estado anterior no habilita duplicado',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush(inscripcionValida());
    lectura().flush(inscrito({estado:null,participanteId:null,posicionPreferida:null,puedeInscribirse:true,puedeRetirarse:false}));
    expect(componente.estado()).toBeNull();componente.inscribir();sinEscritura();
  });
  it('GET posterior con version mayor puede mostrar expulsion concurrente',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush(inscripcionValida());
    lectura().flush(inscrito({version:7,estado:'EXPULSADO',jugadoresAceptados:1,cuposDisponibles:3,puedeRetirarse:false}));
    expect(componente.estado()?.estado).toBe('EXPULSADO');expect(boton('.enviar-inscripcion')).toBeNull();
  });
  it('respuesta incompleta del POST no anuncia exito y consulta sin modificar permisos',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush({partidoId:10,estado:'ACEPTADO'});
    expect(componente.mensaje()).toBe('');expect(componente.estado()).toBeNull();expect(componente.ocupado()).toBe('consulta');
    lectura().flush(inscrito());expect(componente.estado()?.estado).toBe('ACEPTADO');sinEscritura();
  });
  it('respuesta de otro partido no eleva artificialmente la version conocida',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush(inscripcionValida({partidoId:11,version:1000}));
    expect(componente.mensaje()).toBe('');lectura().flush(inscrito());
    expect(componente.estado()?.version).toBe(6);
  });
  it('respuesta con cupos y estado incompatibles no anuncia exito',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush(inscripcionValida({estadoPartido:'COMPLETO',cuposDisponibles:2}));
    expect(componente.mensaje()).toBe('');lectura().flush(inscrito());expect(componente.estado()?.estado).toBe('ACEPTADO');
  });
  it('retiro confirmado conserva piso de version aunque falle el GET inmediato',()=>{
    dato();decidir();retiro().flush(respuesta({version:8}));lectura().flush({}, {status:500,statusText:'Error'});
    expect(componente.estado()).toBeNull();componente.consultar();lectura().flush({...base,version:7});
    expect(componente.estado()).toBeNull();sinRetiro();
    componente.consultar();lectura().flush(final({version:8}));expect(componente.estado()?.estado).toBe('RETIRADO');
  });
  it('retiro confirmado rechaza GET de version igual pero posicion contradictoria',()=>{
    dato();decidir();retiro().flush(respuesta());lectura().flush(final({posicionPreferida:'ARQUERO'}));
    expect(componente.estado()).toBeNull();expect(componente.error()).toContain('verificar');sinEscritura();
  });
  it('cuenta nueva no hereda piso de una sesion anterior',()=>{
    dato({version:99});sesion.next({...usuario,id:3});fixture.detectChanges();
    componente.consultar();lectura().flush({...base,usuarioId:3,version:2,participanteId:22});
    expect(componente.estado()?.usuarioId).toBe(3);expect(componente.estado()?.version).toBe(2);
  });
  it('partido nuevo no hereda piso del anterior',()=>{
    dato({version:99});fixture.componentRef.setInput('partidoId',11);fixture.detectChanges();
    componente.consultar();http.expectOne({url:`${environment.apiUrl}/partidos/11/mi-inscripcion`,method:'GET'}).flush({...base,partidoId:11,version:2});
    expect(componente.estado()?.partidoId).toBe(11);expect(componente.estado()?.version).toBe(2);
  });
  it('GET que supera 20 segundos se cancela sin recuperar permisos',fakeAsync(()=>{
    dato();componente.consultar();const req=lectura();tick(19_999);expect(componente.ocupado()).toBe('consulta');
    tick(1);expect(req.cancelled).toBeTrue();expect(componente.ocupado()).toBeNull();
    expect(componente.estado()).toBeNull();expect(componente.error()).toContain('tardó demasiado');
    http.expectNone(r=>true);
  }));
  it('POST de inscripcion que supera 30 segundos no se reenvia',fakeAsync(()=>{
    sinInscripcion();componente.inscribir();const req=inscripcion();tick(29_999);expect(componente.ocupado()).toBe('envio');
    tick(1);expect(req.cancelled).toBeTrue();expect(componente.ocupado()).toBeNull();expect(componente.estado()).toBeNull();
    expect(componente.error()).toContain('Puede haberse aplicado');componente.inscribir();http.expectNone(r=>true);
  }));
  it('POST de retiro que supera 30 segundos no se reenvia',fakeAsync(()=>{
    dato();decidir();const req=retiro();tick(30_000);expect(req.cancelled).toBeTrue();
    expect(componente.ocupado()).toBeNull();expect(componente.estado()).toBeNull();
    expect(componente.error()).toContain('Puede haberse aplicado');componente.confirmarRetiro();http.expectNone(r=>true);
  }));
  it('429 de inscripcion muestra espera sin reintento',()=>{
    sinInscripcion();componente.inscribir();inscripcion().flush({}, {status:429,statusText:'Too Many Requests'});
    expect(componente.error()).toContain('Demasiadas solicitudes');expect(componente.estado()).toBeNull();http.expectNone(r=>true);
  });
  it('422 de retiro exige nueva consulta y no repite POST',()=>{
    dato();decidir();retiro().flush({}, {status:422,statusText:'Invalid'});
    expect(componente.error()).toContain('validar la solicitud');expect(componente.estado()).toBeNull();http.expectNone(r=>true);
  });
});
