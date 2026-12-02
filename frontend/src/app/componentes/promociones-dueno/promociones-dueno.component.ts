import { ChangeDetectionStrategy, Component, Input, OnChanges, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { PromocionesDuenoService, PromocionCancha, NuevaPromocion } from '../../services/promociones-dueno.service';
import { fechaArgentina } from '../../models/agenda';

@Component({
  selector: 'app-promociones-dueno',
  imports: [CommonModule, FormsModule],
  templateUrl: './promociones-dueno.component.html',
  styleUrl: './promociones-dueno.component.css',
  changeDetection: ChangeDetectionStrategy.Eager
})
export class PromocionesDuenoComponent implements OnChanges {
  @Input() canchas: any[] = [];
  promociones: PromocionCancha[] = [];
  cargando = false;
  guardando = false;
  desactivandoId: number | null = null;
  error = '';
  exito = '';
  form: {canchaId: string; titulo: string; descuentoPct: number; fechaDesde: string;
    fechaHasta: string; horaInicio: string; horaFin: string} = {
      canchaId: '', titulo: 'Descuento en horario libre', descuentoPct: 10,
      fechaDesde: fechaArgentina(), fechaHasta: fechaArgentina(), horaInicio: '15:00', horaFin: '18:00'
    };

  constructor(private api: PromocionesDuenoService) {}

  ngOnChanges(cambios: SimpleChanges): void {
    if (!cambios['canchas']) return;
    if (!this.form.canchaId && this.canchas.length) this.form.canchaId = String(this.canchas[0].id);
    if (cambios['canchas'].firstChange) this.actualizar();
  }

  actualizar(): void {
    this.cargando = true; this.error = '';
    this.api.listar().subscribe({
      next: p => { this.promociones = p; this.cargando = false; },
      error: e => { this.error = e?.error?.message || 'No pudimos consultar tus promociones.'; this.cargando = false; }
    });
  }
  crear(): void {
    this.error = ''; this.exito = '';
    const p = this.form;
    if (!p.canchaId || !p.titulo.trim() || p.fechaDesde > p.fechaHasta ||
        p.descuentoPct < 5 || p.descuentoPct > 50 || !p.horaInicio || !p.horaFin || p.horaInicio >= p.horaFin) {
      this.error = 'Revisá cancha, fechas, descuento y horario.'; return;
    }
    if (this.guardando) return;
    this.guardando = true;
    const datos: NuevaPromocion = {
      canchaId: Number(p.canchaId), titulo: p.titulo.trim(), descuentoPct: p.descuentoPct,
      fechaDesde: p.fechaDesde, fechaHasta: p.fechaHasta,
      horaInicio: p.horaInicio, horaFin: p.horaFin
    };
    this.api.crear(datos).subscribe({
      next: () => { this.guardando = false; this.exito = 'Promoción creada. Se aplicará a reservas nuevas que cumplan el rango completo.'; this.actualizar(); },
      error: e => { this.guardando = false; this.error = e?.error?.message || 'No se pudo guardar la promoción.'; }
    });
  }
  desactivar(p: PromocionCancha): void {
    if (!p.activa || this.desactivandoId) return;
    if (!window.confirm(`¿Desactivar la promoción "${p.titulo}"? Las reservas ya creadas conservarán su precio.`)) return;
    this.desactivandoId = p.id; this.error = ''; this.exito = '';
    this.api.desactivar(p.id).subscribe({
      next: () => { this.desactivandoId = null; this.exito = 'Promoción desactivada.'; this.actualizar(); },
      error: e => { this.desactivandoId = null; this.error = e?.error?.message || 'No se pudo desactivar.'; }
    });
  }
}
