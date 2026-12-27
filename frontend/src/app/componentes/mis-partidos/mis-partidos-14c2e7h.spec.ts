import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { By } from '@angular/platform-browser';
import { BehaviorSubject, of } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { CanchaService } from '../../services/cancha.service';
import { environment } from '../../../environments/environment';
import type { PartidoListado, PartidoPagina } from '../../models/partido';
import type { PartidoAdministracion } from '../../services/partido.service';
import type { PartidoParticipanteGestionResponse, PartidoParticipantePaginaResponse } from '../../models/partido-participante';
import { MisPartidosComponent } from './mis-partidos.component';
import { PartidoParticipantesComponent } from './partido-participantes.component';

describe('MisPartidosComponent recuperacion 14C2E7H',()=>{
  let fixture: ComponentFixture<MisPartidosComponent>;
  let comp: MisPartidosComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario|null>;
  const usuario: Usuario={id:2,name:'Organizador',email:'organizador@example.invalid',role:'usuario'};
  const url=`${environment.apiUrl}/partidos`;
  const base: PartidoListado={id:10,titulo:'Partido prueba',descripcion:null,modalidad:'FUTBOL_5',
    estado:'ABIERTO',tipoInscripcion:'APROBACION',fecha:'2099-12-21',horaInicio:'20:00:00',horaFin:'21:00:00',
    ciudadId:1,ciudad:'Concordia',provincia:'Entre Ríos',ubicacion:'Cancha prueba',organizadorId:2,organizadorNombre:'Organizador',
    cuposTotales:4,jugadoresAceptados:1,cuposDisponibles:3,precioPorJugador:null,vinculadoAReserva:false};
  const otro: PartidoListado={...base,id:11,titulo:'Otro partido'};
  function listado(contenido: PartidoListado[]=[base,otro]): PartidoPagina {
    return {contenido,pagina:0,tamanio:20,totalElementos:contenido.length,totalPaginas:contenido.length?1:0,primera:true,ultima:true};
  }
  function detalle(version=7, cambios:Partial<PartidoListado>={}, permisos:Partial<PartidoAdministracion>={}): PartidoAdministracion {
    return {partido:{...base,...cambios},version,puedeEditar:true,puedeCancelar:true,motivoNoEditable:null,...permisos};
  }
  const organizador={participanteId:2,usuarioId:2,nombre:'Organizador',estado:'ACEPTADO' as const,posicionPreferida:'ARQUERO' as const,
    organizador:true,createdAt:'2026-12-20T20:00:00',updatedAt:'2026-12-20T20:00:00'};
  const jugador={...organizador,participanteId:17,usuarioId:31,nombre:'Jugador pendiente',estado:'PENDIENTE' as const,organizador:false};
  const aceptado={...jugador,estado:'ACEPTADO' as const};
  function participantes(cambios:Partial<PartidoParticipantePaginaResponse>={}): PartidoParticipantePaginaResponse {
    return {partidoId:10,version:7,estadoPartido:'ABIERTO',tipoInscripcion:'APROBACION',cuposTotales:4,
      jugadoresAceptados:1,solicitudesPendientes:1,cuposDisponibles:3,contenido:[organizador,jugador],
      pagina:0,tamanio:20,totalElementos:2,totalPaginas:1,primera:true,ultima:true,...cambios};
  }
  function actividadAceptada(): PartidoParticipantePaginaResponse {
    return participantes({version:8,jugadoresAceptados:2,cuposDisponibles:2,solicitudesPendientes:0,contenido:[organizador,aceptado]});
  }
  function respuesta(): PartidoParticipanteGestionResponse {
    return {partidoId:10,participanteId:17,usuarioId:31,estado:'ACEPTADO',posicionPreferida:'ARQUERO',
      estadoPartido:'ABIERTO',cuposTotales:4,jugadoresAceptados:2,solicitudesPendientes:0,cuposDisponibles:2,version:8};
  }
  function leerListado() {return http.expectOne(r=>r.method==='GET' && r.url===`${url}/mis-partidos` && r.params.get('pagina')==='0');}
  function leerDetalle(id=10) {return http.expectOne({method:'GET',url:`${url}/${id}/administracion`});}
  function leerParticipantes(filtro='') {return http.expectOne(r=>r.method==='GET' && r.url===`${url}/10/participantes` &&
    r.params.get('estado')===(filtro||null));}
  function aceptar() {return http.expectOne({method:'POST',url:`${url}/10/participantes/17/aceptar`});}
  function hijo(): PartidoParticipantesComponent {
    fixture.detectChanges();
    return fixture.debugElement.query(By.directive(PartidoParticipantesComponent)).componentInstance;
  }
  function texto():string {fixture.detectChanges();return fixture.nativeElement.textContent;}
  function abrir(id=10,d=detalle()):void {comp.abrirDetalle(id);leerDetalle(id).flush(d);fixture.detectChanges();}
  function abrirParticipantes(): PartidoParticipantesComponent {
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());fixture.detectChanges();
    leerDetalle().flush(detalle());fixture.detectChanges();return h;
  }
  function decidir(h:PartidoParticipantesComponent):void {
    h.prepararDecision(17,'aceptar');h.confirmarDecision();
  }
  function noEscritura():void {http.expectNone(r=>r.method!=='GET');}
  beforeEach(()=>{
    sesion=new BehaviorSubject<Usuario|null>(usuario);
    TestBed.configureTestingModule({imports:[MisPartidosComponent],providers:[
      provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
      {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}},
      {provide:CanchaService,useValue:{listarCiudades:()=>of([{id:1,nombre:'Concordia'}])}}
    ]});
    http=TestBed.inject(HttpTestingController);
    fixture=TestBed.createComponent(MisPartidosComponent);comp=fixture.componentInstance;fixture.detectChanges();
    leerListado().flush(listado());fixture.detectChanges();
  });
  afterEach(()=>{http.verify();fixture.destroy();});

  it('confirmacion de POST fija piso de version para administracion aunque GET posterior falle',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());
    leerParticipantes().flush({}, {status:500,statusText:'Error'});fixture.detectChanges();
    expect(comp.administracionLista()).toBeFalse();expect(h.resultado()).toBeNull();
    comp.sincronizarAdministracion();leerDetalle().flush(detalle(7));fixture.detectChanges();
    expect(comp.administracionLista()).toBeFalse();expect(comp.errorSincronizacion()).toContain('no coincide');
    comp.iniciarCancelacion();expect(comp.cancelacion()).toBeNull();
    comp.sincronizarAdministracion();leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));fixture.detectChanges();
    expect(comp.administracionLista()).toBeTrue();expect(comp.detalle()?.version).toBe(8);
  });
  it('cerrar detalle no elimina piso observado y respuesta menor no reabre permisos',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());
    leerParticipantes().flush({}, {status:500,statusText:'Error'});
    comp.cerrarDetalle();fixture.detectChanges();
    comp.abrirDetalle(10);leerDetalle().flush(detalle(7));fixture.detectChanges();
    expect(comp.detalle()).toBeNull();expect(comp.errorDetalle()).toContain('no es válida');
    comp.abrirDetalle(10);leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));
    expect(comp.detalle()?.version).toBe(8);
  });
  it('piso de un partido no bloquea detalle de otro partido con version menor',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());
    leerParticipantes().flush({}, {status:500,statusText:'Error'});
    comp.abrirDetalle(11);leerDetalle(11).flush(detalle(2,{id:11,titulo:'Otro partido'}));
    expect(comp.detalle()?.version).toBe(2);expect(comp.detalle()?.partido.id).toBe(11);
  });
  it('sincronizacion de permisos que supera 20 segundos permite solo reconsulta',fakeAsync(()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());
    const req=leerDetalle();tick(20_000);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(comp.sincronizandoAdministracion()).toBeFalse();
    expect(comp.administracionLista()).toBeFalse();expect(comp.errorSincronizacion()).toContain('tardó demasiado');
    comp.iniciarEdicion();expect(comp.borrador()).toBeNull();http.expectNone(r=>true);
    comp.sincronizarAdministracion();leerDetalle().flush(detalle());expect(comp.administracionLista()).toBeTrue();
  }));
  it('consulta inicial de detalle que excede 20 segundos no muestra permisos',fakeAsync(()=>{
    comp.abrirDetalle(10);const req=leerDetalle();tick(20_000);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(comp.detalle()).toBeNull();
    expect(comp.cargandoDetalle()).toBeFalse();expect(comp.errorDetalle()).toContain('tardó demasiado');
    http.expectNone(r=>true);comp.abrirDetalle(10);leerDetalle().flush(detalle());expect(comp.administracionLista()).toBeTrue();
  }));
  it('listado privado que excede 20 segundos deja de cargar y permite actualizar',fakeAsync(()=>{
    comp.actualizar();const req=leerListado();tick(20_000);
    expect(req.cancelled).toBeTrue();expect(comp.cargando()).toBeFalse();expect(comp.resultado()).toBeNull();
    expect(comp.error()).toContain('tardó demasiado');http.expectNone(r=>true);
    comp.actualizar();leerListado().flush(listado());expect(comp.resultado()?.contenido.length).toBe(2);
  }));
});
