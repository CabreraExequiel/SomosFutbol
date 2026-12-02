import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges, Output, SimpleChanges } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { catchError, forkJoin, of } from 'rxjs';
import { Bloqueo, Disponibilidad, fechaArgentina } from '../../models/agenda';
import { CanchaService } from '../../services/cancha.service';
import { ReservaService } from '../../services/reserva.service';

type Vista = 'dia' | 'semana';
type EstadoTurno = 'libre' | 'pendiente' | 'confirmada' | 'bloqueado' | 'ocupado' | 'no-disponible';
interface DiaAgenda { fecha: string; etiqueta: string; disponibilidad: Disponibilidad | null; error: boolean; }
interface TurnoAgenda { inicio: string; fin: string; estado: EstadoTurno; reserva: any | null; }

@Component({
  selector: 'app-calendario-dueno',
  imports: [CommonModule, FormsModule],
  templateUrl: './calendario-dueno.component.html',
  styleUrl: './calendario-dueno.component.css',
  changeDetection: ChangeDetectionStrategy.Eager
})
export class CalendarioDuenoComponent implements OnChanges {
  @Input() canchas: any[] = [];
  @Input() reservas: any[] = [];
  @Output() abrirDetalle = new EventEmitter<number>();
  @Output() abrirAgenda = new EventEmitter<any>();

  vista: Vista = 'semana';
  canchaId = '';
  fechaBase = fechaArgentina();
  hoy = fechaArgentina();
  dias: DiaAgenda[] = [];
  bloqueos: Bloqueo[] = [];
  cargando = false;
  cargandoBloqueos = false;
  error = '';
  private secuencia = 0;

  constructor(private canchasService: CanchaService, private reservasService: ReservaService) {}

  ngOnChanges(cambios: SimpleChanges): void {
    if (!cambios['canchas']) return;
    const existe = this.canchas.some(c => String(c.id) === this.canchaId);
    if (!existe) {
      this.canchaId = this.canchas.length ? String(this.canchas[0].id) : '';
      this.cargarCancha();
    }
  }

  get canchaSeleccionada(): any | null {
    return this.canchas.find(c => String(c.id) === this.canchaId) ?? null;
  }

  seleccionarCancha(id: string): void {
    this.canchaId = id;
    this.cargarCancha();
  }

  cambiarVista(vista: Vista): void { this.vista = vista; this.cargarDias(); }
  cambiarFecha(fecha: string): void {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(fecha)) return;
    this.fechaBase = fecha;
    this.cargarDias();
  }
  mover(direccion: number): void {
    this.fechaBase = this.sumarDias(this.fechaBase, direccion * (this.vista === 'semana' ? 7 : 1));
    this.cargarDias();
  }
  irHoy(): void { this.fechaBase = fechaArgentina(); this.cargarDias(); }
  actualizar(): void { this.cargarCancha(); }

  private cargarCancha(): void {
    this.secuencia++;
    this.bloqueos = [];
    if (!this.canchaId) { this.dias = []; this.cargando = false; return; }
    this.cargandoBloqueos = true;
    const id = Number(this.canchaId);
    this.canchasService.bloqueos(id).subscribe({
      next: b => { if (String(id) === this.canchaId) this.bloqueos = b; this.cargandoBloqueos = false; },
      error: () => { if (String(id) === this.canchaId) this.bloqueos = []; this.cargandoBloqueos = false; }
    });
    this.cargarDias();
  }

  private cargarDias(): void {
    const serie = ++this.secuencia;
    if (!this.canchaId || !this.fechaBase) { this.dias = []; return; }
    this.error = '';
    const id = Number(this.canchaId);
    const base = this.vista === 'semana' ? this.inicioSemana(this.fechaBase) : this.fechaBase;
    const fechas = Array.from({length: this.vista === 'semana' ? 7 : 1}, (_, i) => this.sumarDias(base, i));
    this.dias = fechas.map(fecha => ({fecha, etiqueta: this.etiqueta(fecha), disponibilidad: null, error: false}));
    const consultas = fechas.map(fecha => {
      if (fecha < this.hoy || fecha > this.sumarDias(this.hoy, 90)) return of(null);
      return this.reservasService.disponibilidad(id, fecha).pipe(catchError(() => of(null)));
    });
    this.cargando = true;
    forkJoin(consultas).subscribe({
      next: datos => {
        if (serie !== this.secuencia) return;
        this.dias = fechas.map((fecha, i) => ({
          fecha, etiqueta: this.etiqueta(fecha), disponibilidad: datos[i],
          error: fecha >= this.hoy && fecha <= this.sumarDias(this.hoy, 90) && !datos[i]
        }));
        this.cargando = false;
      },
      error: () => {
        if (serie !== this.secuencia) return;
        this.cargando = false;
        this.error = 'No pudimos cargar la disponibilidad. Reintentá.';
      }
    });
  }

  private fechaUtc(fecha: string): Date { return new Date(`${fecha}T12:00:00Z`); }
  private sumarDias(fecha: string, dias: number): string {
    const d = this.fechaUtc(fecha);
    d.setUTCDate(d.getUTCDate() + dias);
    return d.toISOString().slice(0, 10);
  }
  private inicioSemana(fecha: string): string {
    const dia = this.fechaUtc(fecha).getUTCDay();
    return this.sumarDias(fecha, -(dia === 0 ? 6 : dia - 1));
  }
  private etiqueta(fecha: string): string {
    return new Intl.DateTimeFormat('es-AR', {timeZone: 'UTC', weekday: 'short', day: '2-digit', month: '2-digit'}).format(this.fechaUtc(fecha));
  }
  private minutos(hora: string): number {
    const [h, m] = hora.split(':').map(Number);
    return h * 60 + m;
  }
  private hora(minutos: number): string {
    return `${String(Math.floor(minutos / 60)).padStart(2,'0')}:${String(minutos % 60).padStart(2,'0')}`;
  }
  private dentro(inicio: number, fin: number, franja: {horaInicio: string; horaFin: string}): boolean {
    return inicio >= this.minutos(franja.horaInicio) && fin <= this.minutos(franja.horaFin);
  }
  private solapa(inicio: number, fin: number, franja: {horaInicio: string; horaFin: string}): boolean {
    return inicio < this.minutos(franja.horaFin) && fin > this.minutos(franja.horaInicio);
  }
  private vigente(r: any): boolean {
    return r.estado === 'CONFIRMADA' || (r.estado === 'PENDIENTE' && (!r.expiresAt || Date.parse(r.expiresAt) > Date.now()));
  }

  reservasDelDia(fecha: string): any[] {
    return this.reservas.filter(r => String(r.canchaId) === this.canchaId && r.fecha === fecha)
      .sort((a,b) => String(a.horaInicio).localeCompare(String(b.horaInicio)));
  }

  turnos(dia: DiaAgenda): TurnoAgenda[] {
    const disponibilidad = dia.disponibilidad;
    if (!disponibilidad) return [];
    const resultado: TurnoAgenda[] = [];
    const reservas = this.reservasDelDia(dia.fecha).filter(r => this.vigente(r));
    const bloqueos = this.bloqueos.filter(b => b.fecha === dia.fecha);
    for (const publicado of disponibilidad.publicados) {
      let inicio = this.minutos(publicado.horaInicio);
      const max = this.minutos(publicado.horaFin);
      while (inicio + 30 <= max) {
        const fin = inicio + 30;
        const reserva = reservas.find(r => this.solapa(inicio, fin, r));
        const bloqueo = bloqueos.some(b => !b.horaInicio || !b.horaFin || this.solapa(inicio, fin, b as {horaInicio:string;horaFin:string}));
        let estado: EstadoTurno = 'no-disponible';
        if (reserva && this.dentro(inicio, fin, {horaInicio: reserva.horaInicio, horaFin: reserva.horaFin})) estado = reserva.estado === 'CONFIRMADA' ? 'confirmada' : 'pendiente';
        else if (bloqueo) estado = 'bloqueado';
        else if (disponibilidad.ocupados.some(f => this.solapa(inicio, fin, f))) estado = 'ocupado';
        else if (disponibilidad.libres.some(f => this.dentro(inicio, fin, f))) estado = 'libre';
        resultado.push({inicio: this.hora(inicio), fin: this.hora(fin), estado, reserva: (estado === 'pendiente' || estado === 'confirmada') ? reserva : null});
        inicio = fin;
      }
    }
    return resultado;
  }

  etiquetaEstado(estado: EstadoTurno): string {
    return ({libre:'Libre', pendiente:'Pendiente', confirmada:'Confirmada', bloqueado:'Bloqueado', ocupado:'Ocupado', 'no-disponible':'No disponible'})[estado];
  }
}
