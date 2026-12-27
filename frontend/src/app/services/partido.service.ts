import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

import { environment } from '../../environments/environment';

import {
  PartidoFiltros,
  PartidoListado,
  PartidoPagina
} from '../models/partido';

export interface PartidoEditarRequest {
  version: number;
  titulo: string;
  descripcion: string | null;
  modalidad: PartidoListado['modalidad'];
  ciudadId: number;
  ubicacion: string;
  fecha: string;
  horaInicio: string;
  horaFin: string;
  cuposTotales: number;
  precioPorJugador: number | null;
  tipoInscripcion: PartidoListado['tipoInscripcion'];
}

export interface PartidoCancelarRequest {
  version: number;
  confirmar: true;
  motivo: string | null;
}

export interface PartidoAdministracion {
  partido: PartidoListado;
  version: number;
  puedeEditar: boolean;
  puedeCancelar: boolean;
  motivoNoEditable: string | null;
}

@Injectable({
  providedIn: 'root'
})
export class PartidoService {

  private readonly http = inject(HttpClient);

  private readonly apiUrl =
    `${environment.apiUrl}/partidos`;

  // Listado publico existente.

  listar(filtros: PartidoFiltros): Observable<PartidoPagina> {

    let params = new HttpParams()
      .set('pagina', filtros.pagina)
      .set('tamanio', filtros.tamanio);

    if (filtros.ciudadId) {
      params = params.set(
        'ciudadId',
        filtros.ciudadId
      );
    }

    if (filtros.modalidad) {
      params = params.set(
        'modalidad',
        filtros.modalidad
      );
    }

    if (filtros.fechaDesde) {
      params = params.set(
        'fechaDesde',
        filtros.fechaDesde
      );
    }

    return this.http.get<PartidoPagina>(
      this.apiUrl,
      { params }
    );
  }

  // Listado privado del organizador autenticado.
  // Incluye partidos historicos y cancelados.

  listarMisPartidos(
    pagina = 0,
    tamanio = 20
  ): Observable<PartidoPagina> {

    const params = new HttpParams()
      .set('pagina', pagina)
      .set('tamanio', tamanio);

    return this.http.get<PartidoPagina>(
      `${this.apiUrl}/mis-partidos`,
      { params }
    );
  }

  // Consulta privada de un encuentro.
  // El backend determina permisos y version vigente.

  consultarAdministracion(
    partidoId: number
  ): Observable<PartidoAdministracion> {

    return this.http.get<PartidoAdministracion>(
      `${this.apiUrl}/${partidoId}/administracion`
    );
  }

  // La version debe proceder de la consulta de administracion.
  // No reenviar automaticamente solicitudes de escritura ante un conflicto.
  editarPartido(
    partidoId: number,
    datos: PartidoEditarRequest
  ): Observable<PartidoAdministracion> {
    return this.http.put<PartidoAdministracion>(
      `${this.apiUrl}/${partidoId}`,
      datos
    );
  }

  cancelarPartido(
    partidoId: number,
    datos: PartidoCancelarRequest
  ): Observable<PartidoAdministracion> {
    return this.http.post<PartidoAdministracion>(
      `${this.apiUrl}/${partidoId}/cancelar`,
      datos
    );
  }
}
