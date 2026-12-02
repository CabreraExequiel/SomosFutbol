import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface PromocionCancha {
  id: number; canchaId: number; canchaNombre: string; titulo: string;
  descuentoPct: number; fechaDesde: string; fechaHasta: string;
  horaInicio: string; horaFin: string; activa: boolean;
}
export type NuevaPromocion = Omit<PromocionCancha, 'id' | 'canchaNombre' | 'activa'>;
export interface CotizacionCancha {
  canchaId: number; precioBase: number; precioFinal: number;
  descuentoPct: number; promocion: string | null;
}

@Injectable({providedIn: 'root'})
export class PromocionesDuenoService {
  private api = environment.apiUrl;
  constructor(private http: HttpClient) {}
  listar(): Observable<PromocionCancha[]> { return this.http.get<PromocionCancha[]>(`${this.api}/dueno/promociones`); }
  crear(datos: NuevaPromocion): Observable<PromocionCancha> { return this.http.post<PromocionCancha>(`${this.api}/dueno/promociones`, datos); }
  desactivar(id: number): Observable<PromocionCancha> { return this.http.patch<PromocionCancha>(`${this.api}/dueno/promociones/${id}/desactivar`, {}); }
  cotizar(canchaId: number, fecha: string, horaInicio: string, horaFin: string): Observable<CotizacionCancha> {
    const params = new HttpParams().set('fecha', fecha).set('horaInicio', horaInicio).set('horaFin', horaFin);
    return this.http.get<CotizacionCancha>(`${this.api}/canchas/${canchaId}/cotizacion`, {params});
  }
}
