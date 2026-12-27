import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';
import { AuthService, Usuario } from '../../services/auth.service';
import { environment } from '../../../environments/environment';
import type {
  EstadoParticipante, PartidoParticipanteListadoResponse,
  PartidoParticipantePaginaResponse
} from '../../models/partido-participante';
import { PartidoParticipantesComponent } from './partido-participantes.component';

describe('PartidoParticipantesComponent 14C2E7D', () => {
  let fixture: ComponentFixture<PartidoParticipantesComponent>;
  let componente: PartidoParticipantesComponent;
  let http: HttpTestingController;
  let sesion: BehaviorSubject<Usuario | null>;
  const usuario: Usuario = { id:2, name:'Organizador', email:'organizador@example.invalid', role:'usuario' };
  const url = `${environment.apiUrl}/partidos/10/participantes`;

  function jugador(n: number, estado: EstadoParticipante = 'PENDIENTE'): PartidoParticipanteListadoResponse {
    return { participanteId:1000+n, usuarioId:100+n, nombre:`Jugador ${n}`, estado,
      posicionPreferida:'DEFENSOR', organizador:false,
      createdAt:'2026-12-20T20:00:00', updatedAt:'2026-12-20T20:10:00' };
  }
  const organizador: PartidoParticipanteListadoResponse = {
    ...jugador(0, 'ACEPTADO'), usuarioId:2, nombre:'Organizador de prueba', organizador:true
  };
  function datos(pagina=0, contenido: PartidoParticipanteListadoResponse[] = [organizador, jugador(1)],
                 total=contenido.length, cambios: Partial<PartidoParticipantePaginaResponse> = {}): PartidoParticipantePaginaResponse {
    return { partidoId:10, version:7, estadoPartido:'ABIERTO', tipoInscripcion:'APROBACION',
      cuposTotales:4, jugadoresAceptados:1, solicitudesPendientes:3, cuposDisponibles:3,
      contenido, pagina, tamanio:20, totalElementos:total, totalPaginas:Math.ceil(total/20),
      primera:pagina===0, ultima:pagina+1>=Math.ceil(total/20), ...cambios };
  }
  function peticion(pagina=0, filtro: EstadoParticipante | '' = '', endpoint=url) {
    return http.expectOne(r => r.url===endpoint && r.method==='GET' &&
      r.params.get('pagina')===String(pagina) && r.params.get('tamanio')==='20' &&
      r.params.get('estado')===(filtro || null));
  }
  function abrir(respuesta = datos()): void {
    componente.alternar();
    peticion().flush(respuesta);
    fixture.detectChanges();
  }
  function filtrar(valor: string): void {
    const select = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value = valor;
    select.dispatchEvent(new Event('change'));
  }
  function texto(): string { fixture.detectChanges(); return fixture.nativeElement.textContent; }
  function veinte(): PartidoParticipanteListadoResponse[] {
    return Array.from({length:20}, (_,i) => jugador(i+1));
  }

  beforeEach(() => {
    sesion = new BehaviorSubject<Usuario | null>(usuario);
    TestBed.configureTestingModule({
      imports:[PartidoParticipantesComponent],
      providers:[provideHttpClient(), provideHttpClientTesting(),
        {provide:AuthService,useValue:{usuario$:sesion.asObservable(),getUsuario:()=>sesion.value}}]
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PartidoParticipantesComponent);
    componente = fixture.componentInstance;
    fixture.componentRef.setInput('partidoId',10);
    fixture.componentRef.setInput('organizadorId',2);
    fixture.detectChanges();
  });
  afterEach(() => { http.verify(); fixture.destroy(); });

  it('no consulta ni muestra nombres hasta que se abre el panel', () => {
    http.expectNone(r=>r.url===url);
    expect(componente.abierto()).toBeFalse();
    expect(componente.resultado()).toBeNull();
    expect(texto()).not.toContain('Jugador 1');
  });
  it('consulta el GET privado paginado sin enviar identidad ni cuerpo', () => {
    componente.alternar();
    const req=peticion();
    expect(req.request.params.keys().sort()).toEqual(['pagina','tamanio']);
    expect(req.request.body).toBeNull();
    req.flush(datos());
    expect(texto()).toContain('Organizador de prueba');
    expect(texto()).toContain('Jugador 1');
    expect(texto()).toContain('Aceptados');
  });
  it('muestra las posiciones y etiquetas de estado', () => {
    abrir();
    expect(texto()).toContain('Defensor');
    expect(texto()).toContain('Pendiente');
    expect(texto()).toContain('Registro:');
  });
  it('filtra solicitudes pendientes y mantiene contadores globales', () => {
    abrir();
    filtrar('PENDIENTE');
    const req=peticion(0,'PENDIENTE');
    expect(req.request.params.keys().sort()).toEqual(['estado','pagina','tamanio']);
    req.flush(datos(0,[jugador(1)],1));
    expect(componente.resultado()?.jugadoresAceptados).toBe(1);
    expect(componente.resultado()?.solicitudesPendientes).toBe(3);
    expect(componente.resultado()?.totalElementos).toBe(1);
    expect(texto()).not.toContain('Organizador de prueba');
  });
  it('pagina y comprueba limites sin pedir una pagina inexistente', () => {
    abrir(datos(0,veinte(),21));
    componente.cambiarPagina(-1);
    componente.cambiarPagina(2);
    http.expectNone(r=>r.url===url);
    componente.cambiarPagina(1);
    peticion(1).flush(datos(1,[jugador(21)],21));
    expect(componente.resultado()?.pagina).toBe(1);
    expect(texto()).toContain('Página 2 de 2');
    expect((fixture.nativeElement.querySelector('.siguiente') as HTMLButtonElement).disabled).toBeTrue();
  });
  it('cambiar el filtro desde la segunda pagina vuelve a cero', () => {
    abrir(datos(0,veinte(),21));
    componente.cambiarPagina(1);
    peticion(1).flush(datos(1,[jugador(21)],21));
    fixture.detectChanges();
    filtrar('ACEPTADO');
    peticion(0,'ACEPTADO').flush(datos(0,[organizador],1));
    expect(componente.resultado()?.pagina).toBe(0);
    expect(componente.filtro()).toBe('ACEPTADO');
  });
  it('actualizar conserva filtro y pagina vigente', () => {
    abrir();
    filtrar('PENDIENTE'); peticion(0,'PENDIENTE').flush(datos(0,veinte(),21));
    componente.cambiarPagina(1); peticion(1,'PENDIENTE').flush(datos(1,[jugador(21)],21));
    componente.actualizar();
    const req = peticion(1,'PENDIENTE');
    expect(req.request.method).toBe('GET');
    req.flush(datos(1,[jugador(21)],21));
    expect(componente.resultado()?.pagina).toBe(1);
  });
  it('bloquea actualizaciones repetidas durante una consulta', () => {
    componente.alternar();
    componente.actualizar();
    componente.actualizar();
    const req=peticion();
    expect(componente.cargando()).toBeTrue();
    req.flush(datos());
    expect(componente.cargando()).toBeFalse();
    http.expectNone(r=>r.url===url);
  });
  it('cerrar cancela la consulta y elimina datos privados', () => {
    abrir();
    componente.actualizar();
    const req=peticion();
    componente.alternar();
    expect(req.cancelled).toBeTrue();
    expect(componente.resultado()).toBeNull();
    expect(texto()).not.toContain('Jugador 1');
  });
  it('cambio de cuenta cancela consultas y oculta el panel', () => {
    abrir();
    componente.actualizar();
    const req=peticion();
    sesion.next({...usuario,id:3});
    expect(req.cancelled).toBeTrue();
    expect(componente.abierto()).toBeFalse();
    expect(componente.resultado()).toBeNull();
    expect(texto()).not.toContain('Ver participantes');
  });
  it('no consulta participantes para un usuario que no organiza el partido', () => {
    fixture.componentRef.setInput('organizadorId',99);
    fixture.detectChanges();
    componente.alternar();
    http.expectNone(r=>r.url===url);
    expect(componente.puedeConsultar()).toBeFalse();
    expect(componente.abierto()).toBeFalse();
  });
  it('sin sesion no realiza consultas', () => {
    sesion.next(null);
    componente.alternar();
    expect(componente.puedeConsultar()).toBeFalse();
    http.expectNone(r=>r.url===url);
  });
  it('al cambiar el partido invalida y cancela la consulta anterior', () => {
    componente.alternar();
    const req=peticion();
    fixture.componentRef.setInput('partidoId',11);
    fixture.detectChanges();
    expect(req.cancelled).toBeTrue();
    expect(componente.resultado()).toBeNull();
    componente.alternar();
    peticion(0,'',`${environment.apiUrl}/partidos/11/participantes`).flush(datos(0,[organizador],1,{partidoId:11}));
    expect(componente.resultado()?.partidoId).toBe(11);
  });
  it('401 elimina el listado anterior y pide iniciar sesion', () => {
    abrir();
    componente.actualizar();
    peticion().flush({}, {status:401,statusText:'Unauthorized'});
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('sesión venció');
    expect(texto()).not.toContain('Jugador 1');
  });
  it('403 no conserva datos privados de una consulta anterior', () => {
    abrir();
    componente.actualizar();
    peticion().flush({}, {status:403,statusText:'Forbidden'});
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('No tenés permiso');
  });
  it('404 muestra partido no disponible', () => {
    componente.alternar();
    peticion().flush({}, {status:404,statusText:'Not Found'});
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('ya no está disponible');
  });
  it('error de servidor admite reintento explicito de lectura', () => {
    componente.alternar();
    peticion().flush({}, {status:500,statusText:'Internal Error'});
    expect(texto()).toContain('No pudimos cargar');
    expect(componente.resultado()).toBeNull();
    (fixture.nativeElement.querySelector('.participantes-reintentar') as HTMLButtonElement).click();
    peticion().flush(datos());
    expect(texto()).toContain('Jugador 1');
  });
  it('descarta una respuesta de otro partido', () => {
    abrir(datos(0,[jugador(1)],1,{partidoId:99}));
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('interpretar');
    expect(texto()).not.toContain('Jugador 1');
  });
  it('rechaza recuentos contradictorios', () => {
    abrir(datos(0,[jugador(1)],1,{cuposDisponibles:99}));
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('interpretar');
  });
  it('rechaza una fila que no corresponde al filtro solicitado', () => {
    abrir();
    filtrar('PENDIENTE');
    peticion(0,'PENDIENTE').flush(datos(0,[organizador],1));
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('interpretar');
  });
  it('muestra resultado vacio sin perder totales globales', () => {
    abrir();
    filtrar('RECHAZADO');
    peticion(0,'RECHAZADO').flush(datos(0,[],0));
    expect(componente.resultado()?.cuposDisponibles).toBe(3);
    expect(texto()).toContain('No hay participantes con este estado');
  });
  it('consulta historial cancelado y muestra estados sin botones de escritura', () => {
    abrir(datos(0,[organizador,jugador(1,'RECHAZADO'),jugador(2,'RETIRADO'),jugador(3,'EXPULSADO')],4,
      {estadoPartido:'CANCELADO',solicitudesPendientes:0}));
    const contenido=texto();
    expect(contenido).toContain('Cancelado (historial)');
    expect(contenido).toContain('Rechazado');
    expect(contenido).toContain('Retirado');
    expect(contenido).toContain('Expulsado');
    const botones=Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>);
    expect(botones.every(b=>!['Aceptar','Rechazar','Expulsar'].includes(b.textContent?.trim() ?? ''))).toBeTrue();
    http.expectNone(r=>r.method!=='GET');
  });
  it('no muestra filas duplicadas ni datos con marca de organizador inconsistente', () => {
    abrir(datos(0,[jugador(1),jugador(1)],2));
    expect(componente.resultado()).toBeNull();
    componente.actualizar();
    peticion().flush(datos(0,[{...jugador(1),organizador:true}],1));
    expect(componente.resultado()).toBeNull();
    expect(texto()).toContain('interpretar');
  });
  it('si se reduce el numero de paginas vuelve una vez al inicio', () => {
    abrir(datos(0,veinte(),21));
    componente.cambiarPagina(1);
    peticion(1).flush(datos(1,[],1));
    const nueva=peticion(0);
    expect(nueva.request.method).toBe('GET');
    nueva.flush(datos(0,[organizador],1));
    expect(componente.resultado()?.pagina).toBe(0);
    expect(componente.cargando()).toBeFalse();
  });
});
