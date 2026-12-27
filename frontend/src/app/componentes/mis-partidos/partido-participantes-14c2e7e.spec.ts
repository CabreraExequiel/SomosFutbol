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

describe('PartidoParticipantesComponent 14C2E7E', () => {
  let fixture: ComponentFixture<PartidoParticipantesComponent>;
  let componente: PartidoParticipantesComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario | null>;
  const usuario: Usuario = { id:2, name:'Organizador', email:'organizador@example.invalid', role:'usuario' };
  const url = `${environment.apiUrl}/partidos/10/participantes`;
  const condiciones = {id:10, organizadorId:2, fecha:'2099-12-20', horaInicio:'20:00:00', vinculadoAReserva:false};
  const pendiente: PartidoParticipanteListadoResponse = {
    participanteId:17, usuarioId:31, nombre:'Jugador pendiente', estado:'PENDIENTE',
    posicionPreferida:'DEFENSOR', organizador:false,
    createdAt:'2026-12-20T20:00:00', updatedAt:'2026-12-20T20:10:00'
  };
  const organizador: PartidoParticipanteListadoResponse = {
    ...pendiente, participanteId:2, usuarioId:2, nombre:'Organizador', estado:'ACEPTADO', organizador:true
  };
  const otra: PartidoParticipanteListadoResponse = {
    ...pendiente, participanteId:18, usuarioId:32, nombre:'Otro jugador'
  };
  function pagina(cambios: Partial<PartidoParticipantePaginaResponse> = {}): PartidoParticipantePaginaResponse {
    return { partidoId:10, version:7, estadoPartido:'ABIERTO', tipoInscripcion:'APROBACION',
      cuposTotales:4, jugadoresAceptados:1, solicitudesPendientes:2, cuposDisponibles:3,
      contenido:[organizador,pendiente,otra], pagina:0, tamanio:20, totalElementos:3,
      totalPaginas:1, primera:true, ultima:true, ...cambios };
  }
  function respuesta(accion: 'aceptar'|'rechazar', cambios: Partial<PartidoParticipanteGestionResponse> = {}): PartidoParticipanteGestionResponse {
    return { partidoId:10, participanteId:17, usuarioId:31, estado:accion==='aceptar'?'ACEPTADO':'RECHAZADO',
      posicionPreferida:'DEFENSOR', estadoPartido:'ABIERTO', cuposTotales:4,
      jugadoresAceptados:accion==='aceptar'?2:1, solicitudesPendientes:1,
      cuposDisponibles:accion==='aceptar'?2:3, version:8, ...cambios };
  }
  function lectura(filtro: EstadoParticipante|'' = '', numero=0) {
    return http.expectOne(r=>r.url===url && r.method==='GET' &&
      r.params.get('estado')===(filtro||null) && r.params.get('pagina')===String(numero) &&
      r.params.get('tamanio')==='20');
  }
  function accion(operacion: 'aceptar'|'rechazar', id=17) {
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
  function preparar(op: 'aceptar'|'rechazar'): void { componente.prepararDecision(17,op); }
  function decidir(op: 'aceptar'|'rechazar'): void { preparar(op); componente.confirmarDecision(); }
  function noEscritura(): void { http.expectNone(r=>r.method!=='GET'); }
  function sinAcciones(): void {
    expect(boton('.decision-aceptar')).toBeNull();
    expect(boton('.decision-rechazar')).toBeNull();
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

  it('muestra decisiones solo junto a solicitudes pendientes que no son del organizador',()=>{
    abrir();
    const filas=fixture.nativeElement.querySelectorAll('.participante-fila');
    expect(filas[0].querySelector('.decision-aceptar')).toBeNull();
    expect(filas[0].querySelector('.decision-rechazar')).toBeNull();
    expect(filas[1].querySelector('.decision-aceptar')).not.toBeNull();
    expect(filas[1].querySelector('.decision-rechazar')).not.toBeNull();
    noEscritura();
  });
  it('requiere confirmacion explicita y muestra el jugador afectado',()=>{
    abrir(); boton('.decision-aceptar').click();
    expect(texto()).toContain('¿Confirmás aceptar a Jugador pendiente?');
    expect(componente.confirmacion()?.participanteId).toBe(17);
    noEscritura();
  });
  it('permite cancelar sin enviar una escritura',()=>{
    abrir(); boton('.decision-rechazar').click();
    expect(texto()).toContain('¿Confirmás rechazar a Jugador pendiente?');
    boton('.decision-cancelar').click();
    expect(componente.confirmacion()).toBeNull();
    expect(boton('.decision-rechazar')).not.toBeNull();
    noEscritura();
  });
  it('acepta una vez y actualiza filas y contadores exclusivamente con GET',()=>{
    abrir(); boton('.decision-aceptar').click(); boton('.decision-confirmar').click();
    const req=accion('aceptar');
    expect(componente.resultado()).toBeNull();
    expect(componente.decidiendo()).toBeTrue();
    req.flush(respuesta('aceptar'));
    expect(componente.resultado()).toBeNull();
    expect(componente.cargando()).toBeTrue();
    lectura().flush(pagina({version:8,jugadoresAceptados:2,cuposDisponibles:2,solicitudesPendientes:1,
      contenido:[organizador,{...pendiente,estado:'ACEPTADO'},otra]}));
    expect(texto()).toContain('Solicitud aceptada.');
    expect(componente.resultado()?.jugadoresAceptados).toBe(2);
    expect(componente.resultado()?.contenido[1].estado).toBe('ACEPTADO');
    expect(componente.decidiendo()).toBeFalse();
  });
  it('rechaza y mantiene cupos existentes tras consultar',()=>{
    abrir(); decidir('rechazar'); accion('rechazar').flush(respuesta('rechazar'));
    lectura().flush(pagina({version:8,solicitudesPendientes:1,contenido:[organizador,{...pendiente,estado:'RECHAZADO'},otra]}));
    expect(texto()).toContain('Solicitud rechazada.');
    expect(componente.resultado()?.cuposDisponibles).toBe(3);
    expect(componente.resultado()?.contenido[1].estado).toBe('RECHAZADO');
  });
  it('si aceptar ocupa el ultimo cupo deja solamente rechazar otras pendientes',()=>{
    abrir(pagina({cuposTotales:2,cuposDisponibles:1}));
    decidir('aceptar');
    accion('aceptar').flush(respuesta('aceptar',{estadoPartido:'COMPLETO',cuposTotales:2,cuposDisponibles:0}));
    lectura().flush(pagina({version:8,estadoPartido:'COMPLETO',cuposTotales:2,jugadoresAceptados:2,cuposDisponibles:0,
      solicitudesPendientes:1,contenido:[organizador,{...pendiente,estado:'ACEPTADO'},otra]}));
    expect(boton('.decision-aceptar')).toBeNull();
    expect(boton('.decision-rechazar')).not.toBeNull();
  });
  it('en partido completo permite rechazar pero impide aceptar incluso por llamada directa',()=>{
    abrir(pagina({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    expect(boton('.decision-aceptar')).toBeNull();
    expect(boton('.decision-rechazar')).not.toBeNull();
    preparar('aceptar'); componente.confirmarDecision(); noEscritura();
    decidir('rechazar'); accion('rechazar').flush(respuesta('rechazar',{estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    lectura().flush(pagina({version:8,estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0,
      solicitudesPendientes:1,contenido:[organizador,{...pendiente,estado:'RECHAZADO'},otra]}));
    expect(componente.resultado()?.estadoPartido).toBe('COMPLETO');
  });
  it('en estado abierto sin cupo no permite aceptar',()=>{
    abrir(pagina({jugadoresAceptados:4,cuposDisponibles:0}));
    expect(boton('.decision-aceptar')).toBeNull();
    expect(boton('.decision-rechazar')).not.toBeNull();
  });
  it('inscripcion directa no ofrece decisiones',()=>{ abrir(pagina({tipoInscripcion:'DIRECTA'})); sinAcciones(); });
  for(const estado of ['EN_CURSO','FINALIZADO','CANCELADO'] as const) {
    it('no permite decidir en estado '+estado,()=>{abrir(pagina({estadoPartido:estado}));sinAcciones();});
  }
  it('partido vinculado a reserva conserva lectura sin decisiones',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,vinculadoAReserva:true});
    fixture.detectChanges(); abrir(); sinAcciones(); expect(texto()).toContain('Jugador pendiente');
  });
  it('partido iniciado no ofrece decisiones',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,fecha:'2000-01-01'});
    fixture.detectChanges(); abrir(); sinAcciones();
  });
  it('sin condiciones confiables no ofrece decisiones',()=>{
    fixture.componentRef.setInput('condiciones',null);
    fixture.detectChanges(); abrir(); sinAcciones();
  });
  it('rechaza intento sobre participante ajeno, organizador y estados resueltos',()=>{
    abrir(pagina({contenido:[organizador,{...pendiente,estado:'ACEPTADO'},{...otra,estado:'RECHAZADO'}]}));
    for(const id of [2,17,18,999]) { componente.prepararDecision(id,'aceptar'); componente.confirmarDecision(); }
    expect(componente.confirmacion()).toBeNull();
    sinAcciones();
  });
  it('bloquea doble confirmacion y otras operaciones durante el POST',()=>{
    abrir(); preparar('aceptar');
    componente.confirmarDecision(); componente.confirmarDecision();
    componente.prepararDecision(18,'rechazar'); componente.confirmarDecision();
    componente.actualizar(); componente.cambiarPagina(1); componente.alternar();
    const req=accion('aceptar');
    http.expectNone(r=>true);
    expect(componente.decidiendo()).toBeTrue();
    expect(componente.abierto()).toBeTrue();
    req.flush(respuesta('aceptar'));
    lectura().flush(pagina({version:8,jugadoresAceptados:2,cuposDisponibles:2,solicitudesPendientes:1,
      contenido:[organizador,{...pendiente,estado:'ACEPTADO'},otra]}));
    expect(componente.error()).toBe('');
    expect(componente.decidiendo()).toBeFalse();
    expect(componente.resultado()?.contenido[1].estado).toBe('ACEPTADO');
    expect(componente.resultado()?.solicitudesPendientes).toBe(1);
    expect(componente.resultado()?.cuposDisponibles).toBe(2);
    http.expectNone(r=>true);
  });
  it('actualizar durante confirmacion invalida la seleccion anterior',()=>{
    abrir(); preparar('aceptar'); componente.actualizar();
    expect(componente.confirmacion()).toBeNull();
    componente.confirmarDecision(); noEscritura();
    lectura().flush(pagina());
  });
  it('cambio de filtro invalida confirmacion y el GET usa el nuevo filtro',()=>{
    abrir(); preparar('aceptar');
    const select=fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value='PENDIENTE';select.dispatchEvent(new Event('change'));
    expect(componente.confirmacion()).toBeNull();
    componente.confirmarDecision(); noEscritura();
    lectura('PENDIENTE').flush(pagina({contenido:[pendiente,otra],totalElementos:2}));
  });
  it('mantiene filtro pendiente al releer y quita solicitud resuelta',()=>{
    abrir(); const select=fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value='PENDIENTE';select.dispatchEvent(new Event('change'));
    lectura('PENDIENTE').flush(pagina({contenido:[pendiente,otra],totalElementos:2}));
    decidir('rechazar');accion('rechazar').flush(respuesta('rechazar'));
    lectura('PENDIENTE').flush(pagina({version:8,solicitudesPendientes:1,contenido:[otra],totalElementos:1}));
    expect(componente.filtro()).toBe('PENDIENTE');
    expect(texto()).not.toContain('Jugador pendiente');
    expect(texto()).toContain('Otro jugador');
  });
  for(const [status,mensaje] of [[401,'sesión venció'],[403,'No tenés permiso'],[404,'ya no está disponible'],[409,'estado o los cupos cambiaron'],[500,'No pudimos confirmar']] as const) {
    it('error '+status+' descarta listado y no reintenta la escritura',()=>{
      abrir(); decidir('aceptar'); accion('aceptar').flush({}, {status,statusText:'Error'});
      expect(componente.resultado()).toBeNull();
      expect(componente.decidiendo()).toBeFalse();
      expect(texto()).toContain(mensaje);
      expect(boton('.decision-aceptar')).toBeNull();
      http.expectNone(r=>true);
      componente.confirmarDecision(); noEscritura();
      boton('.participantes-reintentar').click();
      lectura().flush(pagina());
      noEscritura();
    });
  }
  it('respuesta de otro participante no confirma ni inicia otra escritura',()=>{
    abrir(); decidir('rechazar');accion('rechazar').flush(respuesta('rechazar',{participanteId:999}));
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('No pudimos confirmar');
    expect(componente.aviso()).toBe('');
    http.expectNone(r=>true);
  });
  it('respuesta de version anterior o inconsistente se descarta',()=>{
    abrir(); decidir('aceptar');accion('aceptar').flush(respuesta('aceptar',{version:7,cuposDisponibles:99}));
    expect(componente.resultado()).toBeNull();
    expect(componente.aviso()).toBe('');
    expect(texto()).toContain('No pudimos confirmar');
  });
  it('error en lectura posterior no reenvia decision confirmada',()=>{
    abrir(); decidir('rechazar');accion('rechazar').flush(respuesta('rechazar'));
    lectura().flush({}, {status:500,statusText:'Error'});
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('Solicitud rechazada.');
    expect(texto()).toContain('No pudimos cargar');
    noEscritura();
  });
  it('cambiar de cuenta durante el POST cancela observacion y borra datos',()=>{
    abrir(); decidir('aceptar');const req=accion('aceptar');
    sesion.next({...usuario,id:3});
    expect(req.cancelled).toBeTrue();
    expect(componente.confirmacion()).toBeNull();
    expect(componente.resultado()).toBeNull();
    expect(componente.decidiendo()).toBeFalse();
    expect(texto()).not.toContain('Jugador pendiente');
    http.expectNone(r=>true);
  });
  it('cambio de partido durante confirmacion no envia la decision anterior',()=>{
    abrir(); preparar('aceptar');fixture.componentRef.setInput('partidoId',11);
    fixture.detectChanges(); componente.confirmarDecision();
    expect(componente.confirmacion()).toBeNull();
    expect(componente.abierto()).toBeFalse();
    noEscritura();
  });
  it('cambio de condiciones durante confirmacion invalida la decision',()=>{
    abrir(); preparar('aceptar');fixture.componentRef.setInput('condiciones',{...condiciones,vinculadoAReserva:true});
    fixture.detectChanges(); componente.confirmarDecision();
    expect(componente.confirmacion()).toBeNull();
    expect(componente.abierto()).toBeFalse();
    noEscritura();
  });
  it('no se decide si el horario acaba de pasar entre seleccion y confirmacion',()=>{
    fixture.componentRef.setInput('condiciones',{...condiciones,fecha:'2026-12-21',horaInicio:'20:00:00'});
    fixture.detectChanges();
    const reloj = spyOn<any>(componente,'ahora').and.returnValue(new Date('2026-12-21T22:59:59Z'));
    abrir(); preparar('aceptar');expect(componente.confirmacion()).not.toBeNull();
    reloj.and.returnValue(new Date('2026-12-21T23:00:00Z'));
    componente.confirmarDecision();
    expect(componente.confirmacion()).toBeNull();
    noEscritura();
  });
});
