import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import type { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import type { EstadoPartido, TipoInscripcionPartido } from '../models/partido';
import type { EstadoParticipante, PosicionJugador } from '../models/partido-participante';

export interface MiInscripcionPartidoResponse {
  partidoId: number;
  usuarioId: number;
  participanteId: number | null;
  estado: EstadoParticipante | null;
  posicionPreferida: PosicionJugador | null;
  organizador: boolean;
  estadoPartido: EstadoPartido;
  tipoInscripcion: TipoInscripcionPartido;
  cuposTotales: number;
  jugadoresAceptados: number;
  cuposDisponibles: number;
  version: number;
  puedeInscribirse: boolean;
  puedeRetirarse: boolean;
}

@Injectable({ providedIn: 'root' })
export class MiInscripcionPartidoService {
  private readonly http = inject(HttpClient);
  consultar(partidoId: number): Observable<MiInscripcionPartidoResponse> {
    return this.http.get<MiInscripcionPartidoResponse>(`${environment.apiUrl}/partidos/${partidoId}/mi-inscripcion`);
  }
}
