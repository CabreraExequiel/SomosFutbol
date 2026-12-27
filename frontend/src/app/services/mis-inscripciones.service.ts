import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { map, timeout, type Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import type { MisInscripcionesPagina, VistaInscripciones } from '../models/mis-inscripciones';
import type { EstadoParticipante } from '../models/partido-participante';

export const estadosInscripcion = {
  PENDIENTE: 'Pendiente', ACEPTADO: 'Aceptado', RECHAZADO: 'Rechazado',
  RETIRADO: 'Retirado', EXPULSADO: 'Expulsado'
} as const;

@Injectable({ providedIn: 'root' })
export class MisInscripcionesService {
  private readonly http = inject(HttpClient);

  listar(vista: VistaInscripciones, estado: EstadoParticipante | '', pagina: number): Observable<MisInscripcionesPagina> {
    const tamanio = 10;
    let params = new HttpParams().set('vista', vista).set('pagina', pagina).set('tamanio', tamanio);
    if (estado) params = params.set('estado', estado);
    return this.http.get<MisInscripcionesPagina>(`${environment.apiUrl}/partidos/mis-inscripciones`, { params }).pipe(
      timeout({ first: 20000 }),
      map(p => {
        const invalida = () => new Error('Listado de inscripciones inválido');
        if (!p || !Array.isArray(p.contenido) || p.pagina !== pagina || p.tamanio !== tamanio ||
            !Number.isSafeInteger(p.totalElementos) || p.totalElementos < 0 ||
            p.totalPaginas !== Math.ceil(p.totalElementos / tamanio) ||
            p.primera !== (pagina === 0) || p.ultima !== (pagina + 1 >= p.totalPaginas) ||
            p.contenido.length !== Math.max(0, Math.min(tamanio, p.totalElementos - pagina * tamanio))) {
          throw invalida();
        }
        const ids = new Set<number>();
        const contenido = p.contenido.map(f => {
          if (!f || !Number.isSafeInteger(f.partidoId) || f.partidoId < 1 || ids.has(f.partidoId) ||
              !Object.hasOwn(estadosInscripcion, f.estado) || (estado && f.estado !== estado) ||
              typeof f.activa !== 'boolean' || (vista !== 'TODAS' && f.activa !== (vista === 'ACTIVAS')) ||
              (f.activa && (!['ACEPTADO', 'PENDIENTE'].includes(f.estado) ||
                ['CANCELADO','FINALIZADO'].includes(f.estadoPartido))) ||
              !['FUTBOL_5','FUTBOL_7','FUTBOL_8','FUTBOL_9','FUTBOL_11'].includes(f.modalidad) ||
              !['ABIERTO','COMPLETO','EN_CURSO','CANCELADO','FINALIZADO'].includes(f.estadoPartido) ||
              !['DIRECTA','APROBACION'].includes(f.tipoInscripcion) ||
              (f.activa && f.estado === 'PENDIENTE' && f.estadoPartido === 'EN_CURSO') ||
              typeof f.titulo !== 'string' || !f.titulo.trim() || typeof f.ciudad !== 'string' ||
              typeof f.fecha !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(f.fecha) ||
              ![f.horaInicio,f.horaFin].every(h => typeof h === 'string' && /^\d{2}:\d{2}/.test(h)) ||
              ![f.jugadoresAceptados, f.cuposTotales, f.cuposDisponibles].every(n => Number.isSafeInteger(n) && n >= 0) ||
              f.jugadoresAceptados + f.cuposDisponibles !== f.cuposTotales ||
              (f.precioPorJugador != null && (!Number.isFinite(f.precioPorJugador) || f.precioPorJugador < 0))) {
            throw invalida();
          }
          ids.add(f.partidoId);
          return { ...f, ubicacion: f.activa ? f.ubicacion : null };
        });
        return { ...p, contenido };
      })
    );
  }
}
