import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type {
  EstadoParticipante, PartidoParticipanteGestionResponse, PartidoParticipanteListadoResponse,
  PartidoParticipantePaginaResponse
} from '../../models/partido-participante';
import { PartidoParticipantesComponent } from './partido-participantes.component';

describe('PartidoParticipantesComponent expulsion 14C2E7F', () => {
  let fixture: ComponentFixture<PartidoParticipantesComponent>;
  let componente: PartidoParticipantesComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario | null>;
  const usuario: Usuario = { id:2, name:'Organizador', email:'organizador@example.invalid', role:'usuario' };
  const url = `${environment.apiUrl}/partidos/10/participantes`;
  const condiciones = {id:10, organizadorId:2, fecha:'2099-12-20', horaInicio:'20:00:00', vinculadoAReserva:false};
  const aceptado: PartidoParticipanteListadoResponse = {
    participanteId:17, usuarioId:31, nombre:'Jugador aceptado', estado:'ACEPTADO',
    posicionPreferida:'DEFENSOR', organizador:false,
    createdAt:'2026-12-20T20:00:00', updatedAt:'2026-12-20T20:10:00'
  };
  const organizador: PartidoParticipanteListadoResponse = {
    ...aceptado, participanteId:2, usuarioId:2, nombre:'Organizador', estado:'ACEPTADO', organizador:true
  };
  const otra: PartidoParticipanteListadoResponse = {
    ...aceptado, participanteId:18, usuarioId:32, nombre:'Otro jugador', estado:'PENDIENTE'
  };
  function pagina(cambios: Partial<PartidoParticipantePaginaResponse> = {}): PartidoParticipantePaginaResponse {
    return { partidoId:10, version:7, estadoPartido:'ABIERTO', tipoInscripcion:'APROBACION',
      cuposTotales:4, jugadoresAceptados:2, solicitudesPendientes:1, cuposDisponibles:2,
      contenido:[organizador,aceptado,otra], pagina:0, tamanio:20, totalElementos:3,
      totalPaginas:1, primera:true, ultima:true, ...cambios };
  }
  function respuesta(cambios: Partial<PartidoParticipanteGestionResponse> = {}): PartidoParticipanteGestionResponse {
    return { partidoId:10, participanteId:17, usuarioId:31, estado:'EXPULSADO',
      posicionPreferida:'DEFENSOR', estadoPartido:'ABIERTO', cuposTotales:4,
      jugadoresAceptados:1, solicitudesPendientes:1, cuposDisponibles:3, version:8, ...cambios };
  }
  function expulsado(cambios: Partial<PartidoParticipantePaginaResponse> = {}): PartidoParticipantePaginaResponse {
    return pagina({version:8,jugadoresAceptados:1,cuposDisponibles:3,
      contenido:[organizador,{...aceptado,estado:'EXPULSADO'},otra],...cambios});
  }
  function lectura(filtro: EstadoParticipante|'' = '', numero=0) {
    return http.expectOne(r=>r.url===url && r.method==='GET' &&
      r.params.get('estado')===(filtro||null) && r.params.get('pagina')===String(numero) &&
      r.params.get('tamanio')==='20');
  }
  function accion(operacion: 'expulsar' = 'expulsar', id=17) {
    const req=http.expectOne({url:`${url}/${id}/${operacion}`,method:'POST'});
    expect(req.request.body).toBeNull();
    expect(req.request.params.keys()).toEqual([]);
    return req;
  }
  function abrir(datos=pagina()): void {
    componente.alternar(); lectura().flush(datos); fixture.detectChanges();
  }
  function boton(selector: string): HTMLButtonElement {
    fixture.detectChanges();
    return fixture.nativeElement.querySelector(selector) as HTMLButtonElement;
  }
  function texto(): string { fixture.detectChanges(); return fixture.nativeElement.textContent; }
  function preparar(): void { componente.prepararDecision(17,'expulsar'); }
  function decidir(): void { preparar(); componente.confirmarDecision(); }
  function noEscritura(): void { http.expectNone(r=>r.method!=='GET'); }
  function sinAcciones(): void {
    expect(boton('.decision-expulsar')).toBeNull();
    noEscritura();
  }
  beforeEach(() => {
    sesion = new BehaviorSubject<Usuario | null>(usuario);
    TestBed.configureTestingModule({imports:[PartidoParticipantesComponent],
      providers:[provideHttpClient(),provideHttpClientTesting(),
        {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}}]});
    http=TestBed.inject(HttpTestingController);
    fixture=TestBed.createComponent(PartidoParticipantesComponent);
    componente=fixture.componentInstance;
    fixture.componentRef.setInput('partidoId',10);
    fixture.componentRef.setInput('organizadorId',2);
    fixture.componentRef.setInput('condiciones', {...condiciones});
    fixture.detectChanges();
  });
  afterEach(()=>{http.verify();fixture.destroy();});

  it('expulsar solo aparece para aceptados distintos del organizador',()=>{
    abrir();const filas=fixture.nativeElement.querySelectorAll('.participante-fila');
    expect(filas[0].querySelector('.decision-expulsar')).toBeNull();
    expect(filas[1].querySelector('.decision-expulsar')).not.toBeNull();
    expect(filas[2].querySelector('.decision-expulsar')).toBeNull();
    expect(filas[2].querySelector('.decision-rechazar')).not.toBeNull();
    noEscritura();
  });
  it('requiere confirmacion con nombre y consecuencia de expulsion',()=>{
    abrir();boton('.decision-expulsar').click();
    expect(texto()).toContain('¿Confirmás expulsar a Jugador aceptado?');
    expect(texto()).toContain('no podrá volver a inscribirse');
    expect(componente.confirmacion()?.accion).toBe('expulsar');noEscritura();
  });
  it('cancelar la expulsion no escribe',()=>{
    abrir();boton('.decision-expulsar').click();boton('.decision-cancelar').click();
    expect(componente.confirmacion()).toBeNull();expect(boton('.decision-expulsar')).not.toBeNull();noEscritura();
  });
  it('expulsa con POST correcto y reconsulta contadores y filas',()=>{
    abrir();boton('.decision-expulsar').click();boton('.decision-confirmar').click();
    const req=accion();expect(componente.decidiendo()).toBeTrue();expect(componente.resultado()).toBeNull();
    req.flush(respuesta());expect(componente.resultado()).toBeNull();expect(componente.cargando()).toBeTrue();
    lectura().flush(expulsado());
    expect(texto()).toContain('Jugador expulsado.');expect(componente.resultado()?.jugadoresAceptados).toBe(1);
    expect(componente.resultado()?.contenido[1].estado).toBe('EXPULSADO');
    expect(boton('.decision-expulsar')).toBeNull();
  });
  it('permite expulsion en inscripcion directa',()=>{
    abrir(pagina({tipoInscripcion:'DIRECTA'}));expect(boton('.decision-expulsar')).not.toBeNull();
    decidir();accion().flush(respuesta());lectura().flush(expulsado({tipoInscripcion:'DIRECTA'}));
    expect(componente.resultado()?.contenido[1].estado).toBe('EXPULSADO');
  });
  it('expulsion de completo reabre solo tras lectura del servidor',()=>{
    abrir(pagina({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    decidir();accion().flush(respuesta({jugadoresAceptados:3,cuposDisponibles:1}));
    lectura().flush(expulsado({jugadoresAceptados:3,cuposDisponibles:1}));
    expect(componente.resultado()?.estadoPartido).toBe('ABIERTO');
    expect(componente.resultado()?.cuposDisponibles).toBe(1);
    expect(boton('.decision-aceptar')).not.toBeNull();
  });
  it('no permite expulsar organizador, pendiente ni id inexistente por llamada directa',()=>{
    abrir();for (const id of [2,18,999]) {componente.prepararDecision(id,'expulsar');componente.confirmarDecision();}
    expect(componente.confirmacion()).toBeNull();noEscritura();
  });
  for(const estado of ['PENDIENTE','RECHAZADO','RETIRADO','EXPULSADO'] as const) {
    it('no ofrece expulsion para '+estado,()=>{
      abrir(pagina({contenido:[organizador,{...aceptado,estado},otra]}));
      sinAcciones();decidir();expect(componente.confirmacion()).toBeNull();noEscritura();
    });
  }
  for(const estadoPartido of ['EN_CURSO','FINALIZADO','CANCELADO'] as const) {
    it('no expulsa partido '+estadoPartido,()=>{abrir(pagina({estadoPartido}));sinAcciones();});
  }
  it('no expulsa con partido vinculado a reserva',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,vinculadoAReserva:true});fixture.detectChanges();
    abrir();sinAcciones();
  });
  it('no expulsa despues del inicio',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,fecha:'2000-01-01'});fixture.detectChanges();
    abrir();sinAcciones();
  });
  it('no expulsa si faltan condiciones confiables',()=>{
    fixture.componentRef.setInput('condiciones',null);fixture.detectChanges();abrir();sinAcciones();
  });
  it('no expulsa con contadores incompatibles con partido completo',()=>{
    abrir(pagina({estadoPartido:'COMPLETO'}));sinAcciones();
  });
  it('no expulsa con cero aceptados',()=>{
    abrir(pagina({jugadoresAceptados:0,cuposDisponibles:4}));sinAcciones();
  });
  it('bloquea doble confirmacion y otra decision mientras procesa la expulsion',()=>{
    abrir();preparar();componente.confirmarDecision();componente.confirmarDecision();
    componente.prepararDecision(18,'rechazar');componente.confirmarDecision();componente.actualizar();componente.alternar();
    const req=accion();http.expectNone(r=>true);expect(componente.abierto()).toBeTrue();
    req.flush(respuesta());lectura().flush(expulsado());
  });
  it('mantiene filtro aceptados y quita expulsado al releer',()=>{
    abrir();const select=fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value='ACEPTADO';select.dispatchEvent(new Event('change'));
    lectura('ACEPTADO').flush(pagina({contenido:[organizador,aceptado],totalElementos:2}));
    decidir();accion().flush(respuesta());
    lectura('ACEPTADO').flush(expulsado({contenido:[organizador],totalElementos:1}));
    expect(componente.filtro()).toBe('ACEPTADO');expect(texto()).not.toContain('Jugador aceptado');
  });
  for(const [status,mensaje] of [[401,'sesión venció'],[403,'No tenés permiso'],[404,'ya no está disponible'],[409,'estado o los cupos cambiaron'],[500,'No pudimos confirmar']] as const) {
    it('error '+status+' descarta listado y no reintenta expulsion',()=>{
      abrir();decidir();accion().flush({}, {status,statusText:'Error'});
      expect(componente.resultado()).toBeNull();expect(componente.decidiendo()).toBeFalse();
      expect(texto()).toContain(mensaje);expect(boton('.decision-expulsar')).toBeNull();
      componente.confirmarDecision();http.expectNone(r=>true);
      boton('.participantes-reintentar').click();lectura().flush(pagina());noEscritura();
    });
  }
  it('respuesta de otra identidad o version anterior no confirma expulsion',()=>{
    abrir();decidir();accion().flush(respuesta({usuarioId:999,version:7}));
    expect(componente.aviso()).toBe('');expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('No pudimos confirmar');http.expectNone(r=>true);
  });
  it('respuesta incoherente que no libera cupo no confirma expulsion',()=>{
    abrir();decidir();accion().flush(respuesta({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    expect(componente.aviso()).toBe('');expect(componente.resultado()).toBeNull();http.expectNone(r=>true);
  });
  it('error en consulta posterior no reenvia expulsion confirmada',()=>{
    abrir();decidir();accion().flush(respuesta());lectura().flush({}, {status:500,statusText:'Error'});
    expect(texto()).toContain('Jugador expulsado.');expect(componente.resultado()).toBeNull();noEscritura();
  });
  it('cambio de cuenta durante POST cancela observacion y elimina informacion',()=>{
    abrir();decidir();const req=accion();sesion.next({...usuario,id:3});
    expect(req.cancelled).toBeTrue();expect(componente.resultado()).toBeNull();
    expect(componente.decidiendo()).toBeFalse();expect(componente.abierto()).toBeFalse();
    expect(texto()).not.toContain('Jugador aceptado');http.expectNone(r=>true);
  });
  it('cambio de partido durante confirmacion cancela la expulsion',()=>{
    abrir();preparar();fixture.componentRef.setInput('partidoId',11);fixture.detectChanges();
    componente.confirmarDecision();expect(componente.confirmacion()).toBeNull();expect(componente.abierto()).toBeFalse();
    noEscritura();
  });
  it('revalida horario entre seleccion y confirmacion',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,fecha:'2026-12-21',horaInicio:'20:00:00'});
    fixture.detectChanges();const reloj=spyOn<any>(componente,'ahora').and.returnValue(new Date('2026-12-21T22:59:59Z'));
    abrir();preparar();expect(componente.confirmacion()).not.toBeNull();
    reloj.and.returnValue(new Date('2026-12-21T23:00:00Z'));componente.confirmarDecision();
    expect(componente.confirmacion()).toBeNull();noEscritura();
  });
});
