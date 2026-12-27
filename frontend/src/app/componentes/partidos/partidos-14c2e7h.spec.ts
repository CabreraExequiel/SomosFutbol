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
import type { MiInscripcionPartidoResponse } from '../../services/mi-inscripcion-partido.service';
import { PartidosComponent } from './partidos.component';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';

describe('PartidosComponent recuperacion 14C2E7H',()=>{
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

  it('listado publico que excede 20 segundos libera carga sin reintento automatico',fakeAsync(()=>{
    comp.actualizar();const req=lecturaListado();tick(20_000);
    expect(req.cancelled).toBeTrue();expect(comp.cargando()).toBeFalse();
    expect(comp.resultado()).toBeNull();expect(comp.error()).toContain('tardó demasiado');
    http.expectNone(r=>true);comp.actualizar();lecturaListado().flush(pagina());fixture.detectChanges();
    expect(comp.resultado()?.contenido.length).toBe(2);expect(comp.error()).toBe('');
  }));
  it('inscripcion que excede 30 segundos conserva incertidumbre en tarjeta sin reenvio',fakeAsync(()=>{
    const h=hijo();h.consultar();lectura().flush(propio);h.inscribir();
    const req=http.expectOne({url:`${url}/10/inscripcion`,method:'POST'});tick(30_000);fixture.detectChanges();
    expect(req.cancelled).toBeTrue();expect(h.ocupado()).toBeNull();expect(h.estado()).toBeNull();
    expect(comp.cuposInciertos().has(10)).toBeTrue();expect(tarjeta().textContent).toContain('Cupos por actualizar');
    http.expectNone(r=>true);
  }));
});
