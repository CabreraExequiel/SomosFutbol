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

describe('MisPartidosComponent sincronizacion 14C2E7G',()=>{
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

  it('detalle inicial actualiza su tarjeta completa con la lectura de administracion',()=>{
    abrir(10,detalle(7,{titulo:'Titulo actualizado',jugadoresAceptados:2,cuposDisponibles:2}));
    expect(comp.resultado()?.contenido[0].titulo).toBe('Titulo actualizado');
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
    expect(comp.detalle()?.version).toBe(7);
  });
  it('consulta de participantes bloquea edicion y cancelacion hasta releer permisos',()=>{
    abrir();const h=hijo();h.alternar();
    expect(comp.administracionLista()).toBeFalse();expect(comp.cuposInciertos().has(10)).toBeTrue();
    comp.iniciarEdicion();comp.iniciarCancelacion();
    expect(comp.borrador()).toBeNull();expect(comp.cancelacion()).toBeNull();
    leerParticipantes().flush(participantes());fixture.detectChanges();
    expect(comp.sincronizandoAdministracion()).toBeTrue();
    expect(h.administracionPendiente).toBeTrue();
    expect(h.puedeDecidir(jugador,'aceptar')).toBeFalse();
    leerDetalle().flush(detalle());fixture.detectChanges();
    expect(comp.administracionLista()).toBeTrue();expect(hijo()).toBe(h);expect(h.abierto()).toBeTrue();
    expect(h.resultado()?.version).toBe(7);
  });
  it('no toma version ni permisos del POST o del listado de participantes',()=>{
    const h=abrirParticipantes();decidir(h);
    expect(comp.administracionLista()).toBeFalse();expect(comp.faseParticipantes()).toBe('decidiendo');
    expect(comp.cuposInciertos().has(10)).toBeTrue();
    aceptar().flush(respuesta());expect(comp.detalle()?.version).toBe(7);
    leerParticipantes().flush(actividadAceptada());fixture.detectChanges();
    expect(comp.resultado()?.contenido[0].jugadoresAceptados).toBe(2);
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
    expect(comp.detalle()?.version).toBe(7);expect(comp.administracionLista()).toBeFalse();
    comp.iniciarCancelacion();expect(comp.cancelacion()).toBeNull();
    leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2},{puedeEditar:false,puedeCancelar:true}));
    expect(comp.detalle()?.version).toBe(8);expect(comp.detalle()?.puedeEditar).toBeFalse();
    expect(comp.administracionLista()).toBeTrue();
    comp.iniciarEdicion();expect(comp.borrador()).toBeNull();
    comp.iniciarCancelacion();expect(comp.cancelacion()?.version).toBe(8);
  });
  it('cupo liberado y reapertura se reflejan desde la consulta y version nueva',()=>{
    abrir(10,detalle(7,{estado:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));
    const h=hijo();h.alternar();leerParticipantes().flush(participantes({estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0,contenido:[organizador,aceptado]}));
    leerDetalle().flush(detalle(7,{estado:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0}));fixture.detectChanges();
    h.prepararDecision(17,'expulsar');h.confirmarDecision();
    http.expectOne({url:`${url}/10/participantes/17/expulsar`,method:'POST'}).flush({...respuesta(),estado:'EXPULSADO',jugadoresAceptados:3,cuposDisponibles:1});
    leerParticipantes().flush(participantes({version:8,jugadoresAceptados:3,cuposDisponibles:1,solicitudesPendientes:0,contenido:[organizador,{...aceptado,estado:'EXPULSADO'}]}));
    leerDetalle().flush(detalle(8,{jugadoresAceptados:3,cuposDisponibles:1}));fixture.detectChanges();
    expect(comp.resultado()?.contenido[0].estado).toBe('ABIERTO');
    expect(comp.resultado()?.contenido[0].cuposDisponibles).toBe(1);
    expect(comp.detalle()?.version).toBe(8);expect(hijo()).toBe(h);
  });
  it('la administracion conserva el panel abierto y filtro al sincronizar misma version',()=>{
    const h=abrirParticipantes();
    h.seleccionarFiltro({target:{value:'PENDIENTE'}} as unknown as Event);
    leerParticipantes('PENDIENTE').flush(participantes({contenido:[jugador],totalElementos:1}));
    leerDetalle().flush(detalle());fixture.detectChanges();
    expect(hijo()).toBe(h);expect(h.abierto()).toBeTrue();expect(h.filtro()).toBe('PENDIENTE');
  });
  it('permisos de solo lectura mas recientes no se convierten en permisos de escritura',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2},{puedeEditar:false,puedeCancelar:false}));
    fixture.detectChanges();comp.iniciarEdicion();comp.iniciarCancelacion();
    expect(comp.borrador()).toBeNull();expect(comp.cancelacion()).toBeNull();
    expect(texto()).toContain('Edición: No disponible');
  });
  it('version de administracion anterior a participantes no habilita acciones',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush(detalle(7));fixture.detectChanges();
    expect(comp.administracionLista()).toBeFalse();expect(comp.errorSincronizacion()).toContain('no coincide');
    comp.iniciarCancelacion();expect(comp.cancelacion()).toBeNull();
    comp.sincronizarAdministracion();leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));
    expect(comp.administracionLista()).toBeTrue();
  });
  it('misma version con contadores contradictorios requiere nueva consulta',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush(detalle(8));expect(comp.administracionLista()).toBeFalse();
    expect(comp.detalle()?.version).toBe(7);
    expect(comp.errorSincronizacion()).toContain('no coincide');
  });
  it('version de administracion mayor invalida filas anteriores sin ciclo automatico',()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());
    leerDetalle().flush(detalle(9,{jugadoresAceptados:2,cuposDisponibles:2}));fixture.detectChanges();
    expect(comp.detalle()?.version).toBe(9);expect(h.resultado()).toBeNull();
    expect(h.error()).toContain('El partido cambió');expect(h.abierto()).toBeTrue();
    http.expectNone(r=>true);
  });
  it('GET de participantes inferior a version conocida se descarta',()=>{
    abrir(10,detalle(8));const h=hijo();h.alternar();leerParticipantes().flush(participantes({version:7}));
    expect(h.resultado()).toBeNull();expect(comp.administracionLista()).toBeFalse();
    expect(comp.cuposInciertos().has(10)).toBeTrue();http.expectNone(r=>true);
  });
  it('si falla POST, bloquea administracion y marca cupos hasta consulta explicita',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush({}, {status:409,statusText:'Conflict'});fixture.detectChanges();
    expect(comp.faseParticipantes()).toBe('error');expect(comp.administracionLista()).toBeFalse();
    expect(texto()).toContain('Cupos por actualizar');
    comp.iniciarEdicion();comp.iniciarCancelacion();expect(comp.borrador()).toBeNull();expect(comp.cancelacion()).toBeNull();
    http.expectNone(r=>true);
    comp.sincronizarAdministracion();leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));
    expect(comp.administracionLista()).toBeTrue();expect(comp.cuposInciertos().has(10)).toBeFalse();noEscritura();
  });
  it('error de administracion admite reconsulta GET y no repite decision',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush({}, {status:500,statusText:'Error'});
    fixture.detectChanges();expect(comp.administracionLista()).toBeFalse();
    expect(h.administracionPendiente).toBeTrue();
    const b=fixture.nativeElement.querySelector('.reconsulta-administracion') as HTMLButtonElement;
    b.click();leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));fixture.detectChanges();
    expect(comp.administracionLista()).toBeTrue();expect(h.administracionPendiente).toBeFalse();noEscritura();
  });
  it('403 de administracion elimina detalle privado y conserva aviso de cupos',()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());
    leerDetalle().flush({}, {status:403,statusText:'Forbidden'});fixture.detectChanges();
    expect(comp.detalle()).toBeNull();expect(comp.errorDetalle()).toContain('No tenés permiso');
    expect(comp.cuposInciertos().has(10)).toBeTrue();
    expect(fixture.debugElement.query(By.directive(PartidoParticipantesComponent))).toBeNull();
  });
  it('cambio de condiciones desde administracion nueva invalida panel anterior',()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());
    leerDetalle().flush(detalle(8,{fecha:'2099-12-22'}));fixture.detectChanges();
    expect(comp.detalle()?.partido.fecha).toBe('2099-12-22');expect(h.abierto()).toBeFalse();
    expect(h.resultado()).toBeNull();
  });
  it('durante POST bloquea navegacion dentro del panel y escritura alternativa',()=>{
    const h=abrirParticipantes();decidir(h);const req=aceptar();
    comp.actualizar();comp.abrirDetalle(11);comp.cerrarDetalle();comp.iniciarEdicion();comp.iniciarCancelacion();comp.sincronizarAdministracion();
    expect(comp.seleccionado()).toBe(10);expect(comp.cancelacion()).toBeNull();expect(comp.borrador()).toBeNull();
    http.expectNone(r=>true);
    req.flush(respuesta());leerParticipantes().flush(actividadAceptada());leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));
  });
  it('cerrar panel de participantes durante consulta cancela GET y actualiza administracion',()=>{
    abrir();const h=hijo();h.alternar();const req=leerParticipantes();fixture.detectChanges();
    h.alternar();expect(req.cancelled).toBeTrue();
    leerDetalle().flush(detalle());expect(comp.administracionLista()).toBeTrue();expect(h.abierto()).toBeFalse();
  });
  it('cambiar partido cancela sincronizacion anterior y no actualiza otra tarjeta',()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());const req=leerDetalle();
    comp.abrirDetalle(11);expect(req.cancelled).toBeTrue();leerDetalle(11).flush(detalle(3,{id:11,titulo:'Otro partido'}));
    fixture.detectChanges();expect(comp.detalle()?.partido.id).toBe(11);
    expect(comp.detalle()?.version).toBe(3);
  });
  it('cambio de cuenta cancela sincronizacion y borra datos privados',()=>{
    abrir();const h=hijo();h.alternar();leerParticipantes().flush(participantes());const req=leerDetalle();
    sesion.next(null);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(comp.resultado()).toBeNull();
    expect(comp.detalle()).toBeNull();expect(comp.seleccionado()).toBeNull();
    expect(texto()).not.toContain('Jugador pendiente');http.expectNone(r=>true);
  });
  it('respuesta de otro organizador no reemplaza detalle ni tarjeta',()=>{
    comp.abrirDetalle(10);leerDetalle().flush(detalle(8,{organizadorId:33}));fixture.detectChanges();
    expect(comp.detalle()).toBeNull();expect(comp.resultado()?.contenido[0]).toEqual(base);
    expect(comp.errorDetalle()).toContain('no es válida');
  });
  it('edicion usa version de administracion recien leida, no la version anterior',()=>{
    const h=abrirParticipantes();decidir(h);aceptar().flush(respuesta());leerParticipantes().flush(actividadAceptada());
    leerDetalle().flush(detalle(8,{jugadoresAceptados:2,cuposDisponibles:2}));fixture.detectChanges();
    comp.iniciarEdicion();expect(comp.borrador()?.version).toBe(8);
    expect(comp.borrador()?.cuposTotales).toBe(4);expect(comp.detalle()?.partido.jugadoresAceptados).toBe(2);
    noEscritura();
  });
  it('cierre de sesion durante escritura cancela observacion y elimina datos del organizador',()=>{
    const h=abrirParticipantes();decidir(h);const req=aceptar();sesion.next(null);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(comp.detalle()).toBeNull();expect(comp.resultado()).toBeNull();
    expect(comp.administracionLista()).toBeFalse();expect(comp.seleccionado()).toBeNull();http.expectNone(r=>true);
  });
});
