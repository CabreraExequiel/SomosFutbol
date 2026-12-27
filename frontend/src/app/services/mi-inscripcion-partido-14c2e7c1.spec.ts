import { TestBed } from '@angular/core/testing';
import { provideHttpClient, HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../environments/environment';
import { MiInscripcionPartidoService, MiInscripcionPartidoResponse } from './mi-inscripcion-partido.service';

describe('MiInscripcionPartidoService 14C2E7C1', () => {
  let servicio: MiInscripcionPartidoService;
  let http: HttpTestingController;
  const url = `${environment.apiUrl}/partidos/10/mi-inscripcion`;
  const respuesta: MiInscripcionPartidoResponse = {
    partidoId: 10, usuarioId: 2, participanteId: null, estado: null, posicionPreferida: null,
    organizador: false, estadoPartido: 'ABIERTO', tipoInscripcion: 'APROBACION',
    cuposTotales: 4, jugadoresAceptados: 1, cuposDisponibles: 3, version: 5,
    puedeInscribirse: true, puedeRetirarse: false
  };
  beforeEach(() => {
    TestBed.configureTestingModule({providers:[provideHttpClient(), provideHttpClientTesting()]});
    servicio = TestBed.inject(MiInscripcionPartidoService);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('consulta la identidad propia sin enviar usuarioId ni cuerpo', () => {
    let datos: MiInscripcionPartidoResponse | undefined;
    servicio.consultar(10).subscribe(r => datos = r);
    const req = http.expectOne(url);
    expect(req.request.method).toBe('GET'); expect(req.request.body).toBeNull(); expect(req.request.params.keys()).toEqual([]);
    req.flush(respuesta); expect(datos).toEqual(respuesta);
  });
  it('consulta nuevamente sin cachear el estado previo', () => {
    servicio.consultar(10).subscribe(); http.expectOne(url).flush(respuesta);
    let datos: MiInscripcionPartidoResponse | undefined;
    servicio.consultar(10).subscribe(r => datos = r);
    const pendiente = {...respuesta, participanteId: 20, estado: 'PENDIENTE' as const, posicionPreferida: 'DEFENSOR' as const, puedeInscribirse:false, puedeRetirarse:true};
    http.expectOne(url).flush(pendiente); expect(datos).toEqual(pendiente);
  });
  it('propaga 401 sin reemplazarlo por una inscripcion inexistente', () => {
    let error: HttpErrorResponse | undefined;
    servicio.consultar(10).subscribe({next:()=>fail('No se esperaba exito'),error:e=>error=e});
    http.expectOne(url).flush({}, {status:401,statusText:'Unauthorized'});
    expect(error?.status).toBe(401);
  });
});
