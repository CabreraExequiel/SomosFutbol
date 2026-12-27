import { ComponentFixture, TestBed } from '@angular/core/testing';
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

describe('MisPartidosComponent regresion 14C2E7I',()=>{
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

  const cuposTrasAlta = {jugadoresAceptados:2,cuposDisponibles:2};

  it('dos clics en confirmar producen una sola aceptación y actualizan los permisos',()=>{
    const h = abrirParticipantes();
    const raiz = fixture.nativeElement as HTMLElement;
    raiz.querySelector<HTMLButtonElement>('.decision-aceptar')!.click();
    fixture.detectChanges();
    const confirmar = raiz.querySelector<HTMLButtonElement>('.decision-confirmar')!;
    confirmar.click();
    confirmar.click();
    const req = aceptar();
    expect(req.request.body).toBeNull();
    expect(req.cancelled).toBeFalse();
    expect(h.decidiendo()).toBeTrue();
    http.expectNone(()=>true);
    req.flush(respuesta());
    leerParticipantes().flush(actividadAceptada());
    expect(comp.administracionLista()).toBeFalse();
    leerDetalle().flush(detalle(8,cuposTrasAlta));
    expect(texto()).toContain('Solicitud aceptada.');
    expect(h.error()).toBe('');
    expect(comp.detalle()?.version).toBe(8);
    expect(comp.administracionLista()).toBeTrue();
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
    http.expectNone(()=>true);
  });

  it('un retiro posterior elimina el aviso de aceptación y deja el cupo disponible',()=>{
    const h = abrirParticipantes();
    decidir(h);
    aceptar().flush(respuesta());
    expect(h.aviso()).toContain('Solicitud aceptada');
    leerParticipantes().flush(participantes({version:9, solicitudesPendientes:0,
      contenido:[organizador,{...aceptado,estado:'RETIRADO'}]}));
    leerDetalle().flush(detalle(9));
    expect(texto()).not.toContain('Solicitud aceptada.');
    expect(h.resultado()?.contenido[1].estado).toBe('RETIRADO');
    expect(comp.resultado()?.contenido[0].cuposDisponibles).toBe(3);
    expect(comp.administracionLista()).toBeTrue();
    expect(fixture.nativeElement.querySelector('.decision-expulsar')).toBeNull();
    noEscritura();
  });

  it('si administración ya avanzó, invalida el aviso y las filas de la versión anterior',()=>{
    const h = abrirParticipantes();
    decidir(h);
    aceptar().flush(respuesta());
    leerParticipantes().flush(actividadAceptada());
    expect(h.aviso()).toContain('Solicitud aceptada');
    leerDetalle().flush(detalle(9));
    fixture.detectChanges();
    expect(h.aviso()).toBe('');
    expect(h.resultado()).toBeNull();
    expect(h.error()).toContain('El partido cambió');
    expect(comp.detalle()?.version).toBe(9);
    expect(comp.resultado()?.contenido[0].cuposDisponibles).toBe(3);
    http.expectNone(()=>true);
  });

  it('el error de lectura conserva el comprobante hasta observar una versión nueva',()=>{
    const h = abrirParticipantes();
    decidir(h);
    aceptar().flush(respuesta());
    leerParticipantes().flush({}, {status:500,statusText:'Error'});
    expect(texto()).toContain('Solicitud aceptada.');
    expect(comp.administracionLista()).toBeFalse();
    comp.sincronizarAdministracion();
    leerDetalle().flush(detalle(9));
    fixture.detectChanges();
    expect(h.aviso()).toBe('');
    expect(comp.administracionLista()).toBeTrue();
    expect(h.resultado()).toBeNull();
    http.expectNone(()=>true);
  });

  it('una fila contradictoria no reactiva aceptar y permite recuperar con solo lecturas',()=>{
    const h = abrirParticipantes();
    decidir(h);
    aceptar().flush(respuesta());
    leerParticipantes().flush({...actividadAceptada(),contenido:[organizador,jugador]});
    fixture.detectChanges();
    expect(h.error()).toContain('interpretar');
    expect(h.resultado()).toBeNull();
    expect(comp.cuposInciertos().has(10)).toBeTrue();
    decidir(h);
    http.expectNone(()=>true);
    h.actualizar();
    leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush(detalle(8,cuposTrasAlta));
    fixture.detectChanges();
    expect(h.error()).toBe('');
    expect(h.resultado()?.contenido[1].estado).toBe('ACEPTADO');
    expect(comp.cuposInciertos().has(10)).toBeFalse();
    expect(comp.administracionLista()).toBeTrue();
    http.expectNone(()=>true);
  });

  it('al salir durante la relectura se elimina el aviso y no se reutiliza el resultado',()=>{
    const h = abrirParticipantes();
    decidir(h);
    aceptar().flush(respuesta());
    const consulta = leerParticipantes();
    expect(h.aviso()).toContain('Solicitud aceptada');
    sesion.next(null);
    fixture.detectChanges();
    expect(consulta.cancelled).toBeTrue();
    expect(h.aviso()).toBe('');
    expect(comp.detalle()).toBeNull();
    expect(comp.resultado()).toBeNull();
    expect(texto()).not.toContain('Jugador pendiente');
    expect(texto()).not.toContain('Solicitud aceptada.');
    http.expectNone(()=>true);
  });
});
