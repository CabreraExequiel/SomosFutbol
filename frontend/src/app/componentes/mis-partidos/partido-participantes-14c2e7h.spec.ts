import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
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

describe('PartidoParticipantesComponent errores y versiones 14C2E7H', () => {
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

  it('no permite volver a una version anterior al actualizar listado',()=>{
    abrir(pagina({version:10}));componente.actualizar();lectura().flush(pagina({version:9}));
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('interpretar');sinAcciones();
  });
  it('descarta contadores contradictorios en una misma version',()=>{
    abrir();componente.actualizar();lectura().flush(pagina({jugadoresAceptados:3,cuposDisponibles:1}));
    expect(componente.resultado()).toBeNull();sinAcciones();
  });
  it('permite cambio de version si los nuevos contadores son validos',()=>{
    abrir();componente.actualizar();lectura().flush(pagina({version:8,jugadoresAceptados:3,cuposDisponibles:1}));
    expect(componente.resultado()?.jugadoresAceptados).toBe(3);expect(componente.resultado()?.version).toBe(8);
  });
  it('expulsion confirmada bloquea GET anterior y conserva minimo al fallar relectura',()=>{
    abrir();decidir();accion().flush(respuesta({version:9}));lectura().flush(pagina({version:8}));
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('interpretar');
    componente.actualizar();lectura().flush(expulsado({version:9}));
    expect(componente.resultado()?.contenido[1].estado).toBe('EXPULSADO');
  });
  it('GET posterior de misma version con fila previa no habilita otra expulsion',()=>{
    abrir();decidir();accion().flush(respuesta());
    lectura().flush(expulsado({contenido:[organizador,aceptado,otra]}));
    expect(componente.resultado()).toBeNull();sinAcciones();decidir();http.expectNone(r=>true);
  });
  it('GET posterior de misma version con cupos diferentes queda invalidado',()=>{
    abrir();decidir();accion().flush(respuesta());lectura().flush(expulsado({jugadoresAceptados:2,cuposDisponibles:2}));
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('interpretar');
  });
  it('consulta de version mayor puede incluir otra decision concurrente',()=>{
    abrir();decidir();accion().flush(respuesta());
    lectura().flush(expulsado({version:10,jugadoresAceptados:2,cuposDisponibles:2,solicitudesPendientes:0,contenido:[organizador,{...aceptado,estado:'EXPULSADO'},{...otra,estado:'ACEPTADO'}]}));
    expect(componente.resultado()?.version).toBe(10);expect(componente.resultado()?.jugadoresAceptados).toBe(2);
  });
  it('cerrar y reabrir voluntariamente no pierde version conocida',()=>{
    abrir(pagina({version:10}));componente.alternar();componente.alternar();lectura().flush(pagina({version:9}));
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('interpretar');
  });
  it('cambio de partido elimina referencia de version anterior',()=>{
    abrir(pagina({version:10}));fixture.componentRef.setInput('partidoId',11);fixture.detectChanges();
    componente.alternar();http.expectOne(r=>r.method==='GET' && r.url===`${environment.apiUrl}/partidos/11/participantes`).flush(pagina({partidoId:11,version:2}));
    expect(componente.resultado()?.partidoId).toBe(11);expect(componente.resultado()?.version).toBe(2);
  });
  it('actividad posterior a POST transmite piso numerico sin datos de participantes',()=>{
    const emitir=spyOn(componente.actividad,'emit');abrir();decidir();accion().flush(respuesta({version:9}));
    expect(emitir).toHaveBeenCalledWith({partidoId:10,fase:'consultando',versionMinima:9});
    lectura().flush(expulsado({version:9}));
  });
  it('GET que supera 20 segundos cancela la observacion y deja reintento manual',fakeAsync(()=>{
    componente.alternar();const req=lectura();tick(19_999);expect(componente.cargando()).toBeTrue();
    tick(1);expect(req.cancelled).toBeTrue();expect(componente.cargando()).toBeFalse();
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('tardó demasiado');
    http.expectNone(r=>true);componente.actualizar();lectura().flush(pagina());expect(componente.resultado()).not.toBeNull();
  }));
  it('POST que supera 30 segundos queda incierto y no se reintenta',fakeAsync(()=>{
    abrir();decidir();const req=accion();tick(29_999);expect(componente.decidiendo()).toBeTrue();
    tick(1);expect(req.cancelled).toBeTrue();expect(componente.decidiendo()).toBeFalse();
    expect(componente.resultado()).toBeNull();expect(componente.error()).toContain('Puede haberse aplicado');
    decidir();http.expectNone(r=>true);
  }));
  it('429 de lectura aconseja esperar sin ciclos de reintento',()=>{
    componente.alternar();lectura().flush({}, {status:429,statusText:'Too Many Requests'});
    expect(componente.error()).toContain('Demasiadas solicitudes');expect(componente.cargando()).toBeFalse();http.expectNone(r=>true);
  });
  it('429 de escritura elimina filas y exige consulta sin reenvio',()=>{
    abrir();decidir();accion().flush({}, {status:429,statusText:'Too Many Requests'});
    expect(componente.error()).toContain('Demasiadas solicitudes');expect(componente.resultado()).toBeNull();http.expectNone(r=>true);
  });
  it('400 de escritura no interpreta detalles HTML del servidor',()=>{
    abrir();decidir();accion().flush({message:'<script>privado</script>'},{status:400,statusText:'Bad Request'});
    expect(componente.error()).toContain('validar la decisión');expect(componente.error()).not.toContain('script');
    expect(componente.resultado()).toBeNull();http.expectNone(r=>true);
  });
});
