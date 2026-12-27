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

describe('PartidosComponent regresion 14C2E7I',()=>{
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

  const alta: MiInscripcionPartidoResponse = {
    ...propio, version:6, estado:'ACEPTADO', participanteId:12, posicionPreferida:'CUALQUIERA',
    jugadoresAceptados:2, cuposDisponibles:2, puedeInscribirse:false, puedeRetirarse:true
  };
  function iniciar(aprobacion=false): PartidoInscripcionComponent {
    const h = hijo();
    h.consultar();
    lectura().flush({...propio, tipoInscripcion:aprobacion ? 'APROBACION' : 'DIRECTA'});
    const boton = tarjeta().querySelector<HTMLButtonElement>('.enviar-inscripcion')!;
    boton.click();
    boton.click();
    const req = http.expectOne({method:'POST',url:`${url}/10/inscripcion`});
    expect(req.request.body).toEqual({posicionPreferida:'CUALQUIERA'});
    expect(req.cancelled).toBeFalse();
    expect(h.ocupado()).toBe('envio');
    req.flush({
      partidoId:10, participanteId:12, posicionPreferida:'CUALQUIERA', version:6, reinscripcion:false,
      estado:aprobacion ? 'PENDIENTE' : 'ACEPTADO', estadoPartido:'ABIERTO',
      jugadoresAceptados:aprobacion ? 1 : 2, cuposDisponibles:aprobacion ? 3 : 2
    }, {status:201,statusText:'Created'});
    expect(h.ocupado()).toBe('consulta');
    expect(comp.cuposInciertos().has(10)).toBeTrue();
    return h;
  }

  it('dos clics generan un alta y una sola lectura de confirmación',()=>{
    const h = iniciar();
    lectura().flush(alta);
    expect(h.estado()?.estado).toBe('ACEPTADO');
    expect(tarjeta().textContent).toContain('Inscripción registrada.');
    expect(tarjeta().querySelector('.enviar-inscripcion')).toBeNull();
    expect(comp.resultado()?.contenido[0].cuposDisponibles).toBe(2);
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
    expect(comp.cuposInciertos().size).toBe(0);
    http.expectNone(()=>true);
  });

  it('una expulsión posterior sustituye el mensaje de alta en la tarjeta',()=>{
    const h = iniciar();
    lectura().flush({...alta, version:7, estado:'EXPULSADO', jugadoresAceptados:1,
      cuposDisponibles:3, puedeRetirarse:false});
    expect(h.estado()?.version).toBe(7);
    expect(tarjeta().textContent).toContain('Participación finalizada por el organizador');
    expect(tarjeta().querySelector('.inscripcion-exito')).toBeNull();
    expect(tarjeta().querySelector('.retiro-iniciar')).toBeNull();
    expect(comp.cuposInciertos().has(10)).toBeFalse();
    http.expectNone(()=>true);
  });

  it('una aprobación inmediata quita la indicación de esperar al organizador',()=>{
    const h = iniciar(true);
    expect(h.mensaje()).toContain('Esperá la decisión');
    lectura().flush({...alta, tipoInscripcion:'APROBACION', version:7});
    expect(tarjeta().textContent).toContain('Inscripción aceptada');
    expect(tarjeta().textContent).not.toContain('Esperá la decisión');
    expect(tarjeta().querySelector('.retiro-iniciar')).not.toBeNull();
    expect(comp.resultado()?.contenido[0].tipoInscripcion).toBe('APROBACION');
    http.expectNone(()=>true);
  });

  it('el rechazo inmediato reemplaza el aviso pendiente y no ofrece otra solicitud',()=>{
    const h = iniciar(true);
    lectura().flush({...alta, tipoInscripcion:'APROBACION', version:7, estado:'RECHAZADO',
      jugadoresAceptados:1, cuposDisponibles:3, puedeRetirarse:false});
    expect(tarjeta().textContent).toContain('Solicitud rechazada');
    expect(h.mensaje()).toBe('');
    expect(tarjeta().querySelector('.enviar-inscripcion')).toBeNull();
    expect(tarjeta().querySelector('.retiro-iniciar')).toBeNull();
    h.inscribir();
    http.expectNone(()=>true);
  });

  it('el ingreso de otro jugador mantiene la confirmación propia y actualiza la ocupación',()=>{
    const h = iniciar();
    lectura().flush({...alta, version:7, jugadoresAceptados:3, cuposDisponibles:1});
    expect(h.mensaje()).toContain('Inscripción registrada');
    expect(tarjeta().querySelector('[role=progressbar]')?.getAttribute('aria-valuenow')).toBe('75');
    expect(comp.resultado()?.contenido[1]).toEqual(otro);
    http.expectNone(()=>true);
  });

  it('una lectura atrasada permite recuperar la tarjeta sin repetir el alta',()=>{
    const h = iniciar();
    lectura().flush(propio);
    expect(tarjeta().textContent).toContain('Cupos por actualizar');
    expect(tarjeta().querySelector('.enviar-inscripcion')).toBeNull();
    expect(h.estado()).toBeNull();
    h.inscribir();
    http.expectNone(()=>true);
    tarjeta().querySelector<HTMLButtonElement>('.consultar-inscripcion')!.click();
    lectura().flush(alta);
    expect(h.error()).toBe('');
    expect(tarjeta().textContent).toContain('Inscripción aceptada');
    expect(comp.cuposInciertos().has(10)).toBeFalse();
    http.expectNone(()=>true);
  });
});
