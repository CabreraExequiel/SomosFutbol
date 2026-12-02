import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface EstadisticasPorCancha {
  canchaId: number;
  canchaNombre: string;
  reservasTotales: number;
  reservasConfirmadas: number;
  reservasPendientes: number;
  reservasCanceladas: number;
  montoReservasConfirmadas: number;
  cobrosAcreditados: number;
  horasConfirmadas: number;
  horasConfiguradas: number;
  ocupacionEstimadaPct: number;
}

export interface EstadisticasDueno {
  desde: string;
  hasta: string;
  reservasTotales: number;
  reservasConfirmadas: number;
  reservasPendientes: number;
  reservasCanceladas: number;
  montoReservasConfirmadas: number;
  cobrosAcreditados: number;
  horasConfirmadas: number;
  horasConfiguradas: number;
  ocupacionEstimadaPct: number;
  canchas: EstadisticasPorCancha[];
}

@Injectable({ providedIn: 'root' })
export class DuenoEstadisticasService {
  private readonly url = `${environment.apiUrl}/dueno/estadisticas`;

  constructor(private http: HttpClient) {}

  consultar(desde: string, hasta: string, canchaId?: number): Observable<EstadisticasDueno> {
    let params = new HttpParams().set('desde', desde).set('hasta', hasta);
    if (canchaId !== undefined) params = params.set('canchaId', canchaId);
    return this.http.get<EstadisticasDueno>(this.url, { params });
  }
}
