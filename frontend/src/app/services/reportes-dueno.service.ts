import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export type TipoReporteDueno = 'reservas' | 'economico' | 'ocupacion';

@Injectable({ providedIn: 'root' })
export class ReportesDuenoService {
  private readonly url = `${environment.apiUrl}/dueno/reportes`;

  constructor(private http: HttpClient) {}

  descargar(tipo: TipoReporteDueno, desde: string, hasta: string, canchaId?: number): Observable<Blob> {
    let params = new HttpParams().set('desde', desde).set('hasta', hasta);
    if (canchaId !== undefined) params = params.set('canchaId', canchaId);
    return this.http.get(`${this.url}/${tipo}.csv`, { params, responseType: 'blob' });
  }
}
