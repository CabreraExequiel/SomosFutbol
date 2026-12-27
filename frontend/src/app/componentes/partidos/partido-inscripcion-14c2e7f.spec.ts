import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type { MiInscripcionPartidoResponse } from '../../services/mi-inscripcion-partido.service';
import type { PartidoParticipanteGestionResponse } from '../../models/partido-participante';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';

describe('PartidoInscripcionComponent retiro 14C2E7F', () => {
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

  it('no permite retiro sin consultar estado propio',()=>{sinRetiro();http.expectNone(r=>true);});
  it('ofrece retiro de aceptado de inscripcion directa con confirmacion',()=>{
    dato();expect(boton('.retiro-iniciar').textContent).toContain('Retirarme del partido');
    boton('.retiro-iniciar').click();expect(texto()).toContain('Se liberará tu cupo.');
    expect(componente.confirmacionRetiro()?.participanteId).toBe(12);sinEscritura();
  });
  it('ofrece retirar solicitud pendiente con confirmacion distinta',()=>{
    dato({estado:'PENDIENTE',tipoInscripcion:'APROBACION',jugadoresAceptados:1,cuposDisponibles:3});
    expect(boton('.retiro-iniciar').textContent).toContain('Retirar solicitud');
    boton('.retiro-iniciar').click();expect(texto()).toContain('retirar tu solicitud');
    sinEscritura();
  });
  it('cancelar la confirmacion no envia un POST',()=>{
    dato();boton('.retiro-iniciar').click();boton('.retiro-cancelar').click();
    expect(componente.confirmacionRetiro()).toBeNull();expect(boton('.retiro-iniciar')).not.toBeNull();sinEscritura();
  });
  it('retira aceptado con POST sin cuerpo y solo emite cupos de la lectura posterior',()=>{
    const emitir=spyOn(componente.resumen,'emit');
    dato();emitir.calls.reset();boton('.retiro-iniciar').click();boton('.retiro-confirmar').click();
    const req=retiro();expect(componente.ocupado()).toBe('retiro');expect(componente.estado()).toBeNull();
    req.flush(respuesta());expect(componente.ocupado()).toBe('consulta');
    expect(emitir).not.toHaveBeenCalled();expect(componente.estado()).toBeNull();
    lectura().flush(final());
    expect(texto()).toContain('Te retiraste del partido.');
    expect(componente.estado()?.estado).toBe('RETIRADO');
    expect(emitir).toHaveBeenCalledOnceWith({partidoId:10,estadoPartido:'ABIERTO',tipoInscripcion:'DIRECTA',
      cuposTotales:4,jugadoresAceptados:1,cuposDisponibles:3});
    expect(boton('.enviar-inscripcion')).not.toBeNull();
    expect(boton('.retiro-iniciar')).toBeNull();
  });
  it('retirar solicitud pendiente conserva los cupos segun el servidor',()=>{
    dato({estado:'PENDIENTE',tipoInscripcion:'APROBACION',jugadoresAceptados:1,cuposDisponibles:3});
    decidir();retiro().flush(respuesta());lectura().flush(final({tipoInscripcion:'APROBACION'}));
    expect(texto()).toContain('Solicitud retirada.');
    expect(componente.estado()?.jugadoresAceptados).toBe(1);
    expect(componente.estado()?.cuposDisponibles).toBe(3);
  });
  it('retirar aceptado en completo permite reabrir segun consulta',()=>{
    dato({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0});
    decidir();retiro().flush(respuesta({jugadoresAceptados:3,cuposDisponibles:1}));
    lectura().flush(final({jugadoresAceptados:3,cuposDisponibles:1}));
    expect(componente.estado()?.estadoPartido).toBe('ABIERTO');
    expect(componente.estado()?.cuposDisponibles).toBe(1);
  });
  it('retirar pendiente de completo no reabre ni habilita inscripcion',()=>{
    dato({estado:'PENDIENTE',tipoInscripcion:'APROBACION',estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0});
    decidir();retiro().flush(respuesta({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    lectura().flush(final({tipoInscripcion:'APROBACION',estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0,puedeInscribirse:false}));
    expect(componente.estado()?.estadoPartido).toBe('COMPLETO');
    expect(boton('.enviar-inscripcion')).toBeNull();
  });
  it('respeta permiso de retiro falso incluso con participacion aceptada',()=>{dato({puedeRetirarse:false});sinRetiro();});
  it('no permite retiro al organizador aun con permiso contradictorio',()=>{dato({organizador:true});sinRetiro();});
  for (const estado of ['RECHAZADO','RETIRADO','EXPULSADO'] as const) {
    it('no retira estado '+estado,()=>{dato({estado});sinRetiro();});
  }
  for (const estadoPartido of ['EN_CURSO','FINALIZADO','CANCELADO'] as const) {
    it('no retira partido '+estadoPartido,()=>{dato({estadoPartido});sinRetiro();});
  }
  it('no retira sin participante a pesar de un permiso contradictorio',()=>{
    dato({estado:null,participanteId:null,posicionPreferida:null});sinRetiro();
  });
  it('no retira con version de cupos inconsistente',()=>{
    dato({estadoPartido:'COMPLETO',jugadoresAceptados:2,cuposDisponibles:2});sinRetiro();
  });
  it('no retira otro usuario',()=>{dato({usuarioId:33});expect(componente.estado()).toBeNull();sinRetiro();});
  it('consulta nueva invalida confirmacion y requiere nueva accion',()=>{
    dato();componente.prepararRetiro();componente.consultar();
    expect(componente.confirmacionRetiro()).toBeNull();componente.confirmarRetiro();sinEscritura();
    lectura().flush(base);expect(componente.estado()?.estado).toBe('ACEPTADO');
  });
  it('bloquea doble confirmacion, nuevas consultas e inscripcion durante el retiro',()=>{
    dato();componente.prepararRetiro();componente.confirmarRetiro();componente.confirmarRetiro();
    componente.prepararRetiro();componente.inscribir();componente.consultar();
    const req=retiro();http.expectNone(r=>true);expect(componente.ocupado()).toBe('retiro');
    req.flush(respuesta());lectura().flush(final());
  });
  for(const [status,mensaje] of [[401,'sesión venció'],[403,'No tenés permiso'],[404,'ya no está disponible'],[409,'Consultá nuevamente'],[500,'No pudimos confirmar el retiro']] as const) {
    it('error '+status+' invalida permisos y no reintenta POST',()=>{
      dato();decidir();retiro().flush({}, {status,statusText:'Error'});
      expect(componente.estado()).toBeNull();expect(componente.ocupado()).toBeNull();
      expect(texto()).toContain(mensaje);expect(boton('.retiro-iniciar')).toBeNull();
      componente.confirmarRetiro();http.expectNone(r=>true);
      componente.consultar();lectura().flush(base);sinEscritura();
    });
  }
  it('respuesta de otro usuario no afirma que hubo retiro ni repite escritura',()=>{
    dato();decidir();retiro().flush(respuesta({usuarioId:99}));
    expect(componente.mensaje()).toBe('');expect(componente.estado()).toBeNull();
    expect(texto()).toContain('No pudimos confirmar');http.expectNone(r=>true);
  });
  it('respuesta inconsistente en version o cupos requiere consulta manual',()=>{
    dato();decidir();retiro().flush(respuesta({version:5,cuposDisponibles:99}));
    expect(componente.estado()).toBeNull();expect(componente.ocupado()).toBeNull();
    expect(componente.error()).toContain('No pudimos confirmar');http.expectNone(r=>true);
  });
  it('si la lectura posterior falla no se recuperan permisos anteriores',()=>{
    dato();decidir();retiro().flush(respuesta());lectura().flush({}, {status:500,statusText:'Error'});
    expect(componente.estado()).toBeNull();expect(componente.mensaje()).toContain('Te retiraste');
    expect(componente.error()).toContain('No pudimos consultar');sinEscritura();
  });
  it('cambio de cuenta cancela observacion y borra confirmacion y datos privados',()=>{
    dato();decidir();const req=retiro();sesion.next({...usuario,id:3});
    expect(req.cancelled).toBeTrue();expect(componente.estado()).toBeNull();
    expect(componente.confirmacionRetiro()).toBeNull();expect(componente.ocupado()).toBeNull();
    expect(boton('.retiro-iniciar')).toBeNull();http.expectNone(r=>true);
  });
  it('cambio de partido invalida confirmacion antigua',()=>{
    dato();componente.prepararRetiro();fixture.componentRef.setInput('partidoId',11);fixture.detectChanges();
    componente.confirmarRetiro();expect(componente.confirmacionRetiro()).toBeNull();expect(componente.estado()).toBeNull();
    sinEscritura();
  });
});
