import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import type { PartidoAdministracion } from './partido.service';

export type AccionPartido = 'iniciar' | 'finalizar';

@Injectable({providedIn: 'root'})
export class PartidoCicloService {
  private readonly http = inject(HttpClient);

  confirmar(id: number, accion: AccionPartido, version: number): Observable<PartidoAdministracion> {
    return this.http.post<PartidoAdministracion>(
      `${environment.apiUrl}/partidos/${id}/${accion}`, {version, confirmar: true}
    );
  }
}
