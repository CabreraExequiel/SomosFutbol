import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { AuthService, type Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type { InscripcionPropia } from '../../models/mis-inscripciones';
import { MisInscripcionesComponent } from './mis-inscripciones.component';

describe('Mis inscripciones 14C2E8E', () => {
  const a: Usuario = {id:2, name:'A', email:'a@example.test', role:'usuario'};
  const b = {...a, id:3, name:'B', email:'b@example.test'};
  const url = environment.apiUrl + '/partidos/mis-inscripciones';
  let sesion: BehaviorSubject<Usuario | null>;
  let fixture: ComponentFixture<MisInscripcionesComponent>;
  let comp: MisInscripcionesComponent;
  let http: HttpTestingController;
  let el: HTMLElement;

  const fila: InscripcionPropia = {
    partidoId:1, titulo:'Encuentro del viernes', modalidad:'FUTBOL_5', fecha:'2030-01-04',
    horaInicio:'18:00:00', horaFin:'19:00:00', ciudad:'Concordia', provincia:'Entre Ríos',
    ubicacion:'Complejo de prueba', precioPorJugador:0, estadoPartido:'ABIERTO', tipoInscripcion:'APROBACION',
    estado:'ACEPTADO', posicionPreferida:'DEFENSOR', cuposTotales:3, jugadoresAceptados:2,
    cuposDisponibles:1, activa:true, version:2
  };
  function pagina(contenido: InscripcionPropia[], numero=0, total=contenido.length) {
    return {contenido,pagina:numero,tamanio:10,totalElementos:total,totalPaginas:Math.ceil(total/10),
      primera:numero===0,ultima:numero+1>=Math.ceil(total/10)};
  }
  function get(vista='ACTIVAS', estado='', numero=0) {
    const r=http.expectOne(x=>x.url===url);
    expect(r.request.method).toBe('GET');
    expect(r.request.params.keys().sort()).toEqual((estado?['estado']:[]).concat('pagina','tamanio','vista'));
    expect(r.request.params.get('pagina')).toBe(String(numero));
    expect(r.request.params.get('tamanio')).toBe('10');
    expect(r.request.params.get('vista')).toBe(vista);
    expect(r.request.params.get('estado')).toBe(estado||null);
    return r;
  }
  const diez = () => Array.from({length:10},(_,i)=>({...fila,partidoId:i+1}));
  beforeEach(() => {
    sesion=new BehaviorSubject<Usuario|null>(a);
    TestBed.configureTestingModule({imports:[MisInscripcionesComponent],providers:[
      provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
      {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}}
    ]});
    http=TestBed.inject(HttpTestingController);
    fixture=TestBed.createComponent(MisInscripcionesComponent);
    comp=fixture.componentInstance;
    el=fixture.nativeElement;
  });
  afterEach(()=>http.verify());

  it('inicia con activas y solo envía los parámetros de la sesión actual',()=>{
    fixture.detectChanges();
    expect(el.textContent).toContain('Cargando');
    get().flush(pagina([fila]));
    fixture.detectChanges();
    for (const valor of ['Fútbol 5','Complejo de prueba','Aceptado','Defensor','18:00','2/3','Gratis']) {
      expect(el.textContent).toContain(valor);
    }
    expect(el.querySelector('time')?.getAttribute('datetime')).toBe(fila.fecha);
    expect(el.querySelectorAll('article button').length).toBe(0);
  });
  it('muestra una solicitud pendiente y el importe',()=>{
    fixture.detectChanges();
    get().flush(pagina([{...fila,estado:'PENDIENTE',precioPorJugador:2300}]));
    fixture.detectChanges();
    expect(el.querySelector('article')?.textContent).toContain('Pendiente');
    expect(el.textContent).toContain('por jugador');
  });
  it('no consulta sin sesión',()=>{
    sesion.next(null); fixture.detectChanges();
    http.expectNone(x=>x.url===url);
    expect(el.textContent).toContain('iniciar sesión');
  });
  it('ofrece buscar partidos en la vista vacía',()=>{
    fixture.detectChanges(); get().flush(pagina([])); fixture.detectChanges();
    expect(el.textContent).toContain('No tenés inscripciones activas');
    expect(el.querySelector('.mensaje a')?.getAttribute('href')).toContain('/partidos');
  });
  it('cambia de vista en el DOM y oculta la ubicación de expulsados incluso si llega de la API',()=>{
    fixture.detectChanges(); get().flush(pagina([fila])); fixture.detectChanges();
    el.querySelectorAll<HTMLButtonElement>('.vistas button')[1].click();
    fixture.detectChanges();
    expect(el.textContent).not.toContain('Complejo de prueba');
    get('HISTORIAL').flush(pagina([{...fila,activa:false,estado:'EXPULSADO'}])); fixture.detectChanges();
    expect(el.querySelector('article')?.textContent).toContain('Expulsado');
    expect(el.textContent).not.toContain('Complejo de prueba');
    expect(comp.resultado()?.contenido[0].ubicacion).toBeNull();
  });
  for(const estado of ['RETIRADO','RECHAZADO'] as const){
    it('filtra el historial por '+estado,()=>{
      fixture.detectChanges(); get().flush(pagina([])); comp.elegir('HISTORIAL');
      get('HISTORIAL').flush(pagina([])); fixture.detectChanges();
      const select=el.querySelector('select')!;
      select.value=estado; select.dispatchEvent(new Event('change'));
      get('HISTORIAL',estado).flush(pagina([{...fila,activa:false,estado}]));
      fixture.detectChanges();
      expect(el.querySelector('article')?.textContent).toContain(comp.estados[estado]);
      comp.elegir('ACTIVAS'); get().flush(pagina([]));
      fixture.detectChanges(); expect(select.value).toBe('');
    });
  }
  it('muestra el partido cancelado separado del estado del jugador',()=>{
    fixture.detectChanges(); get().flush(pagina([]));
    comp.elegir('TODAS');
    get('TODAS').flush(pagina([{...fila,activa:false,estadoPartido:'CANCELADO'}]));
    fixture.detectChanges();
    expect(el.textContent).toContain('Partido cancelado');
    expect(el.textContent).not.toContain('Complejo de prueba');
  });
  it('cancela la respuesta en vuelo al cambiar de usuario',()=>{
    fixture.detectChanges(); const anterior=get(); sesion.next(b);
    expect(anterior.cancelled).toBeTrue(); get().flush(pagina([]));
    expect(comp.resultado()?.totalElementos).toBe(0);
  });
  it('no hereda inscripciones ni filtros al cambiar de cuenta',()=>{
    fixture.detectChanges(); get().flush(pagina([])); comp.filtrar('ACEPTADO');
    get('ACTIVAS','ACEPTADO').flush(pagina([fila])); fixture.detectChanges();
    expect(el.textContent).toContain(fila.titulo);
    sesion.next(b); fixture.detectChanges();
    expect(el.textContent).not.toContain(fila.titulo);
    get().flush(pagina([])); sesion.next(null);
    expect(comp.resultado()).toBeNull();
  });
  it('anula la consulta al destruir el componente',()=>{
    fixture.detectChanges(); const r=get(); fixture.destroy(); expect(r.cancelled).toBeTrue();
    sesion.next(b); http.expectNone(x=>x.url===url);
  });
  it('cancela una vista obsoleta y permite quitar un filtro sin resultados',()=>{
    fixture.detectChanges(); const r=get(); comp.elegir('TODAS'); expect(r.cancelled).toBeTrue();
    get('TODAS').flush(pagina([])); comp.filtrar('PENDIENTE');
    get('TODAS','PENDIENTE').flush(pagina([])); fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.mensaje button')!.click(); get('TODAS').flush(pagina([]));
  });
  it('respeta los límites y reinicia la página al filtrar',()=>{
    fixture.detectChanges(); get().flush(pagina(diez(),0,11)); comp.mover(-1); comp.mover(1);
    get('ACTIVAS','',1).flush(pagina([fila],1,11)); comp.mover(1);
    comp.filtrar('PENDIENTE'); get('ACTIVAS','PENDIENTE').flush(pagina([]));
  });
  it('recupera la primera página si desaparece la última al actualizar',()=>{
    fixture.detectChanges(); get().flush(pagina(diez(),0,11)); comp.mover(1);
    get('ACTIVAS','',1).flush(pagina([],1,10)); get().flush(pagina(diez()));
    expect(comp.resultado()?.pagina).toBe(0);
  });
  it('muestra un error seguro y reintenta',()=>{
    fixture.detectChanges(); get().flush('detalle interno',{status:500,statusText:'Error'});
    fixture.detectChanges(); expect(el.textContent).not.toContain('detalle interno');
    el.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    get().flush(pagina([])); expect(comp.error()).toBe('');
  });
  it('descarta una página con identificadores duplicados',()=>{
    fixture.detectChanges(); get().flush(pagina([fila,fila]));
    expect(comp.resultado()).toBeNull(); expect(comp.error()).toBeTruthy();
  });
  it('descarta resultados de otra vista',()=>{
    fixture.detectChanges(); get().flush(pagina([{...fila,activa:false}]));
    expect(comp.resultado()).toBeNull(); expect(comp.error()).toBeTruthy();
  });
  it('evita envíos duplicados al actualizar',()=>{
    fixture.detectChanges(); comp.actualizar(); get().flush(pagina([]));
    comp.actualizar(); comp.actualizar(); get().flush(pagina([]));
  });

  it('descarta estados de partido desconocidos antes de mostrar la tarjeta',()=>{
    fixture.detectChanges();
    get().flush({...pagina([fila]),contenido:[{...fila,estadoPartido:'DESCONOCIDO'}]});
    expect(comp.resultado()).toBeNull(); expect(comp.error()).toBeTruthy();
  });
  it('cancela la solicitud y elimina el contenido al cerrar sesión con una actualización pendiente',()=>{
    fixture.detectChanges(); get().flush(pagina([fila])); fixture.detectChanges();
    comp.actualizar(); const solicitud=get(); sesion.next(null); fixture.detectChanges();
    expect(solicitud.cancelled).toBeTrue();
    expect(el.textContent).not.toContain(fila.titulo);
    expect(el.querySelector('article')).toBeNull();
    expect(comp.cargando()).toBeFalse();
  });
});
