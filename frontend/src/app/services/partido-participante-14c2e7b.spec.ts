import { TestBed } from '@angular/core/testing';
import { provideHttpClient, HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../environments/environment';
import { PartidoParticipanteService } from './partido-participante.service';
import type {
  PartidoInscripcionResponse, PartidoParticipanteGestionResponse,
  PartidoParticipantePaginaResponse
} from '../models/partido-participante';

describe('PartidoParticipanteService 14C2E7B', () => {
  const base = `${environment.apiUrl}/partidos/42`;
  let servicio: PartidoParticipanteService;
  let http: HttpTestingController;

  const inscripcion: PartidoInscripcionResponse = {
    participanteId: 17, partidoId: 42, estado: 'ACEPTADO',
    posicionPreferida: 'DEFENSOR', estadoPartido: 'COMPLETO',
    jugadoresAceptados: 2, cuposDisponibles: 0, version: 1, reinscripcion: false
  };
  const gestion: PartidoParticipanteGestionResponse = {
    partidoId: 42, participanteId: 17, usuarioId: 6, estado: 'ACEPTADO',
    posicionPreferida: 'DEFENSOR', estadoPartido: 'COMPLETO', cuposTotales: 2,
    jugadoresAceptados: 2, solicitudesPendientes: 0, cuposDisponibles: 0, version: 2
  };
  const pagina: PartidoParticipantePaginaResponse = {
    partidoId: 42, version: 1, estadoPartido: 'ABIERTO', tipoInscripcion: 'APROBACION',
    cuposTotales: 2, jugadoresAceptados: 1, solicitudesPendientes: 1, cuposDisponibles: 1,
    contenido: [{ participanteId: 17, usuarioId: 6, nombre: 'Jugador de prueba',
      estado: 'PENDIENTE', posicionPreferida: 'DEFENSOR', organizador: false,
      createdAt: '2026-12-01T10:00:00', updatedAt: '2026-12-01T10:00:00' }],
    pagina: 0, tamanio: 20, totalElementos: 1, totalPaginas: 1, primera: true, ultima: true
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    servicio = TestBed.inject(PartidoParticipanteService);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('inscribe directamente con POST 201 y solo la posicion', () => {
    let respuesta: PartidoInscripcionResponse | undefined;
    const datos = { posicionPreferida: 'DEFENSOR' as const, usuarioId: 999 };
    servicio.inscribir(42, datos).subscribe(r => respuesta = r);
    const req = http.expectOne(`${base}/inscripcion`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ posicionPreferida: 'DEFENSOR' });
    req.flush(inscripcion, {status: 201, statusText: 'Created'});
    expect(respuesta).toEqual(inscripcion);
  });

  it('conserva una solicitud pendiente y los cupos devueltos por el servidor', () => {
    const esperado: PartidoInscripcionResponse = { ...inscripcion, estado: 'PENDIENTE',
      posicionPreferida: 'CUALQUIERA', estadoPartido: 'ABIERTO', jugadoresAceptados: 1, cuposDisponibles: 1 };
    let respuesta: PartidoInscripcionResponse | undefined;
    servicio.inscribir(42, {posicionPreferida: 'CUALQUIERA'}).subscribe(r => respuesta = r);
    const req = http.expectOne(`${base}/inscripcion`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({posicionPreferida: 'CUALQUIERA'});
    req.flush(esperado, {status: 201, statusText: 'Created'});
    expect(respuesta).toEqual(esperado);
  });

  it('conserva el indicador de reinscripcion HTTP 200', () => {
    const esperado = {...inscripcion, reinscripcion: true, version: 3};
    let respuesta: PartidoInscripcionResponse | undefined;
    servicio.inscribir(42, {posicionPreferida: 'DEFENSOR'}).subscribe(r => respuesta = r);
    http.expectOne(`${base}/inscripcion`).flush(esperado);
    expect(respuesta).toEqual(esperado);
  });

  it('lista participantes con paginacion por defecto sin filtro de estado', () => {
    let respuesta: PartidoParticipantePaginaResponse | undefined;
    servicio.listarParticipantes(42).subscribe(r => respuesta = r);
    const req = http.expectOne(r => r.url === `${base}/participantes`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('pagina')).toBe('0');
    expect(req.request.params.get('tamanio')).toBe('20');
    expect(req.request.params.has('estado')).toBeFalse();
    req.flush(pagina);
    expect(respuesta).toEqual(pagina);
  });

  it('envia estado y paginacion sin enviar identidad del actor', () => {
    const esperado = {...pagina, pagina: 1, tamanio: 10, primera: false, contenido: []};
    let respuesta: PartidoParticipantePaginaResponse | undefined;
    servicio.listarParticipantes(42, {estado: 'PENDIENTE', pagina: 1, tamanio: 10}).subscribe(r => respuesta = r);
    const req = http.expectOne(r => r.url === `${base}/participantes`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.keys().sort()).toEqual(['estado', 'pagina', 'tamanio']);
    expect(req.request.params.get('estado')).toBe('PENDIENTE');
    expect(req.request.params.get('pagina')).toBe('1');
    expect(req.request.params.get('tamanio')).toBe('10');
    req.flush(esperado);
    expect(respuesta).toEqual(esperado);
  });

  for (const caso of [
    { accion: 'aceptar', estado: 'ACEPTADO' },
    { accion: 'rechazar', estado: 'RECHAZADO' },
    { accion: 'expulsar', estado: 'EXPULSADO' }
  ] as const) {
    it(`${caso.accion} utiliza participanteId en la ruta y cuerpo nulo`, () => {
      const esperado: PartidoParticipanteGestionResponse = {...gestion, estado: caso.estado};
      let respuesta: PartidoParticipanteGestionResponse | undefined;
      servicio[caso.accion](42, 17).subscribe(r => respuesta = r);
      const req = http.expectOne(`${base}/participantes/17/${caso.accion}`);
      expect(req.request.method).toBe('POST');
      expect(req.request.body).toBeNull();
      req.flush(esperado);
      expect(respuesta).toEqual(esperado);
    });
  }

  it('retira al jugador autenticado sin enviar usuarioId o participanteId', () => {
    const esperado: PartidoParticipanteGestionResponse = {...gestion, estado: 'RETIRADO',
      estadoPartido: 'ABIERTO', jugadoresAceptados: 1, cuposDisponibles: 1};
    let respuesta: PartidoParticipanteGestionResponse | undefined;
    servicio.retirar(42).subscribe(r => respuesta = r);
    const req = http.expectOne(`${base}/inscripcion/retirar`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    req.flush(esperado);
    expect(respuesta).toEqual(esperado);
  });

  it('propaga HTTP 401 de la consulta privada', () => {
    let error: HttpErrorResponse | undefined;
    servicio.listarParticipantes(42).subscribe({ next: () => fail('No se esperaba exito'), error: e => error = e });
    http.expectOne(r => r.url === `${base}/participantes`).flush({message:'Sesion vencida'}, {status:401,statusText:'Unauthorized'});
    expect(error?.status).toBe(401);
  });

  it('propaga HTTP 409 sin repetir una escritura', () => {
    let error: HttpErrorResponse | undefined;
    servicio.aceptar(42, 17).subscribe({ next: () => fail('No se esperaba exito'), error: e => error = e });
    const url = `${base}/participantes/17/aceptar`;
    http.expectOne(url).flush({message:'Sin cupos'}, {status:409,statusText:'Conflict'});
    expect(error?.status).toBe(409);
    http.expectNone(url);
  });

  it('propaga error de red sin reenviar el retiro', () => {
    let error: HttpErrorResponse | undefined;
    servicio.retirar(42).subscribe({ next: () => fail('No se esperaba exito'), error: e => error = e });
    const url = `${base}/inscripcion/retirar`;
    http.expectOne(url).error(new ProgressEvent('error'));
    expect(error?.status).toBe(0);
    http.expectNone(url);
  });
});
