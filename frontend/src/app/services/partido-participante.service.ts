import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import type { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import type {
  PartidoInscripcionRequest, PartidoInscripcionResponse,
  PartidoParticipanteFiltros, PartidoParticipanteGestionResponse,
  PartidoParticipantePaginaResponse
} from '../models/partido-participante';

@Injectable({ providedIn: 'root' })
export class PartidoParticipanteService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiUrl}/partidos`;

  // La identidad se obtiene del JWT mediante el interceptor existente.
  // No enviar identificadores de actor ni reintentar escrituras automaticamente.
  inscribir(partidoId: number, datos: PartidoInscripcionRequest): Observable<PartidoInscripcionResponse> {
    return this.http.post<PartidoInscripcionResponse>(
      `${this.apiUrl}/${partidoId}/inscripcion`,
      { posicionPreferida: datos.posicionPreferida }
    );
  }

  // Consulta privada del organizador, nunca del estado propio del jugador.
  listarParticipantes(partidoId: number, filtros: PartidoParticipanteFiltros = {}): Observable<PartidoParticipantePaginaResponse> {
    let params = new HttpParams()
      .set('pagina', filtros.pagina ?? 0)
      .set('tamanio', filtros.tamanio ?? 20);
    if (filtros.estado !== undefined) {
      params = params.set('estado', filtros.estado);
    }
    return this.http.get<PartidoParticipantePaginaResponse>(
      `${this.apiUrl}/${partidoId}/participantes`, { params }
    );
  }

  aceptar(partidoId: number, participanteId: number): Observable<PartidoParticipanteGestionResponse> {
    return this.decidir(partidoId, participanteId, 'aceptar');
  }

  rechazar(partidoId: number, participanteId: number): Observable<PartidoParticipanteGestionResponse> {
    return this.decidir(partidoId, participanteId, 'rechazar');
  }

  expulsar(partidoId: number, participanteId: number): Observable<PartidoParticipanteGestionResponse> {
    return this.decidir(partidoId, participanteId, 'expulsar');
  }

  retirar(partidoId: number): Observable<PartidoParticipanteGestionResponse> {
    return this.http.post<PartidoParticipanteGestionResponse>(
      `${this.apiUrl}/${partidoId}/inscripcion/retirar`, null
    );
  }

  private decidir(partidoId: number, participanteId: number, accion: 'aceptar' | 'rechazar' | 'expulsar'): Observable<PartidoParticipanteGestionResponse> {
    return this.http.post<PartidoParticipanteGestionResponse>(
      `${this.apiUrl}/${partidoId}/participantes/${participanteId}/${accion}`, null
    );
  }
}
