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
import type { MiInscripcionPartidoResponse } from '../../services/mi-inscripcion-partido.service';
import { PartidosComponent } from './partidos.component';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';

describe('PartidosComponent sincronizacion 14C2E7G',()=>{
  let fixture: ComponentFixture<PartidosComponent>;
  let comp: PartidosComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario|null>;
  const usuario: Usuario={id:2,name:'Jugador',email:'jugador@example.invalid',role:'usuario'};
  const url=`${environment.apiUrl}/partidos`;
  const partido: PartidoListado={id:10,titulo:'Partido prueba',descripcion:null,modalidad:'FUTBOL_5',
    estado:'ABIERTO',tipoInscripcion:'DIRECTA',fecha:'2099-12-21',horaInicio:'20:00:00',horaFin:'21:00:00',
    ciudadId:1,ciudad:'Concordia',provincia:'Entre Ríos',ubicacion:'Cancha prueba',
    organizadorId:7,organizadorNombre:'Organizador',cuposTotales:4,jugadoresAceptados:1,cuposDisponibles:3,
    precioPorJugador:null,vinculadoAReserva:false};
  const otro: PartidoListado={...partido,id:11,titulo:'Otro partido'};
  function pagina(contenido:PartidoListado[]=[partido,otro]): PartidoPagina {
    return {contenido,pagina:0,tamanio:20,totalElementos:contenido.length,totalPaginas:contenido.length?1:0,primera:true,ultima:true};
  }
  const propio: MiInscripcionPartidoResponse={partidoId:10,usuarioId:2,participanteId:null,estado:null,posicionPreferida:null,
    organizador:false,estadoPartido:'ABIERTO',tipoInscripcion:'DIRECTA',cuposTotales:4,jugadoresAceptados:1,cuposDisponibles:3,
    version:5,puedeInscribirse:true,puedeRetirarse:false};
  function lecturaListado() {return http.expectOne(r=>r.method==='GET' && r.url===url && r.params.get('pagina')==='0');}
  function lectura() {return http.expectOne({url:`${url}/10/mi-inscripcion`,method:'GET'});}
  function hijo():PartidoInscripcionComponent {
    fixture.detectChanges();
    return fixture.debugElement.queryAll(By.directive(PartidoInscripcionComponent))[0].componentInstance;
  }
  function tarjeta():HTMLElement {fixture.detectChanges();return fixture.nativeElement.querySelector('.partido-card');}
  beforeEach(()=>{
    sesion=new BehaviorSubject<Usuario|null>(usuario);
    TestBed.configureTestingModule({imports:[PartidosComponent],providers:[
      provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
      {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}},
      {provide:CanchaService,useValue:{listarCiudades:()=>of([{id:1,nombre:'Concordia'}])}}
    ]});
    http=TestBed.inject(HttpTestingController);fixture=TestBed.createComponent(PartidosComponent);comp=fixture.componentInstance;
    fixture.detectChanges();lecturaListado().flush(pagina());fixture.detectChanges();
  });
  afterEach(()=>{http.verify();fixture.destroy();});

  it('GET privado actualiza solo tarjeta correspondiente y no emite identidad al listado',()=>{
    const h=hijo();h.consultar();expect(comp.cuposInciertos().has(10)).toBeTrue();expect(comp.cuposInciertos().has(11)).toBeFalse();
    lectura().flush({...propio,jugadoresAceptados:2,cuposDisponibles:2});
    expect(comp.resultado()?.contenido[0]).toEqual({...partido,jugadoresAceptados:2,cuposDisponibles:2});
    expect(comp.resultado()?.contenido[1]).toEqual(otro);expect(comp.cuposInciertos().has(10)).toBeFalse();
    expect(hijo()).toBe(h);
  });
  it('al consultar oculta contadores incompletos hasta obtener lectura valida',()=>{
    hijo().consultar();expect(tarjeta().textContent).toContain('Cupos por actualizar');
    expect(tarjeta().querySelector('[role=progressbar]')).toBeNull();
    lectura().flush(propio);
    expect(tarjeta().querySelector('[role=progressbar]')).not.toBeNull();
  });
  it('durante inscripcion no anticipa estado completo con respuesta del POST',()=>{
    const h=hijo();h.consultar();lectura().flush({...propio,jugadoresAceptados:3,cuposDisponibles:1});
    h.inscribir();expect(comp.cuposInciertos().has(10)).toBeTrue();
    http.expectOne({url:`${url}/10/inscripcion`,method:'POST'}).flush({partidoId:10,participanteId:12,estado:'ACEPTADO',
      posicionPreferida:'CUALQUIERA',estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0,version:6,reinscripcion:false});
    expect(comp.cuposInciertos().has(10)).toBeTrue();expect(comp.resultado()?.contenido[0].estado).toBe('ABIERTO');
    lectura().flush({...propio,estado:'ACEPTADO',participanteId:12,posicionPreferida:'CUALQUIERA',estadoPartido:'COMPLETO',
      jugadoresAceptados:4,cuposDisponibles:0,puedeInscribirse:false,puedeRetirarse:true,version:6});
    expect(comp.resultado()?.contenido[0].estado).toBe('COMPLETO');expect(comp.cuposInciertos().has(10)).toBeFalse();
    expect(tarjeta().textContent).toContain('Completo');
  });
  it('retiro de completo reabre tarjeta solo mediante GET posterior',()=>{
    const h=hijo();h.consultar();lectura().flush({...propio,estado:'ACEPTADO',participanteId:12,posicionPreferida:'DEFENSOR',
      estadoPartido:'COMPLETO',jugadoresAceptados:4,cuposDisponibles:0,puedeInscribirse:false,puedeRetirarse:true});
    h.prepararRetiro();h.confirmarRetiro();expect(comp.cuposInciertos().has(10)).toBeTrue();
    http.expectOne({url:`${url}/10/inscripcion/retirar`,method:'POST'}).flush({partidoId:10,usuarioId:2,participanteId:12,
      estado:'RETIRADO',posicionPreferida:'DEFENSOR',estadoPartido:'ABIERTO',cuposTotales:4,jugadoresAceptados:3,
      solicitudesPendientes:0,cuposDisponibles:1,version:6});
    expect(comp.resultado()?.contenido[0].estado).toBe('COMPLETO');
    lectura().flush({...propio,estado:'RETIRADO',participanteId:12,posicionPreferida:'DEFENSOR',
      jugadoresAceptados:3,cuposDisponibles:1,version:6});
    expect(comp.resultado()?.contenido[0].estado).toBe('ABIERTO');
    expect(comp.resultado()?.contenido[0].cuposDisponibles).toBe(1);expect(comp.cuposInciertos().has(10)).toBeFalse();
  });
  it('error de escritura mantiene cupos inciertos y no reenvia POST',()=>{
    const h=hijo();h.consultar();lectura().flush(propio);h.inscribir();
    http.expectOne({url:`${url}/10/inscripcion`,method:'POST'}).flush({}, {status:409,statusText:'Conflict'});
    expect(comp.cuposInciertos().has(10)).toBeTrue();expect(tarjeta().textContent).toContain('Cupos por actualizar');
    http.expectNone(r=>true);
    h.consultar();lectura().flush(propio);expect(comp.cuposInciertos().has(10)).toBeFalse();
    http.expectNone(r=>r.method!=='GET');
  });
  it('lectura posterior fallida mantiene aviso sin presentar el resultado como actual',()=>{
    const h=hijo();h.consultar();lectura().flush(propio);h.inscribir();
    http.expectOne({url:`${url}/10/inscripcion`,method:'POST'}).flush({partidoId:10,estado:'ACEPTADO'});
    lectura().flush({}, {status:500,statusText:'Error'});
    expect(comp.cuposInciertos().has(10)).toBeTrue();expect(tarjeta().querySelector('[role=progressbar]')).toBeNull();
  });
  it('resumen incoherente o de otro partido no limpia incertidumbre',()=>{
    comp.marcarOcupacionIncierta(10);
    const datos={partidoId:10,estadoPartido:'ABIERTO' as const,tipoInscripcion:'DIRECTA' as const,cuposTotales:4,jugadoresAceptados:2,cuposDisponibles:99};
    comp.actualizarResumen(datos);comp.actualizarResumen({...datos,partidoId:999,cuposDisponibles:2});
    expect(comp.resultado()?.contenido[0]).toEqual(partido);expect(comp.cuposInciertos().has(10)).toBeTrue();
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
  });
  it('actualizacion general reemplaza tarjetas y elimina marca incierta del listado anterior',()=>{
    const h=hijo();h.consultar();const req=lectura();
    comp.actualizar();fixture.detectChanges();expect(req.cancelled).toBeTrue();
    lecturaListado().flush(pagina([{...partido,jugadoresAceptados:2,cuposDisponibles:2},otro]));
    fixture.detectChanges();expect(comp.cuposInciertos().has(10)).toBeFalse();
    expect(comp.resultado()?.contenido[0].jugadoresAceptados).toBe(2);
  });
  it('cierre de sesion borra estado privado sin mostrar cupos posiblemente antiguos',()=>{
    const h=hijo();h.consultar();const req=lectura();sesion.next(null);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(h.estado()).toBeNull();
    expect(comp.cuposInciertos().has(10)).toBeTrue();expect(tarjeta().textContent).toContain('Cupos por actualizar');
  });
});
