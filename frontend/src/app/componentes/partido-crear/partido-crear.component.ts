import { Component, inject, signal, OnInit, DestroyRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, NgForm } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { environment } from '../../../environments/environment';
import { CanchaService } from '../../services/cancha.service';
import { ModalidadPartido, TipoInscripcionPartido, PartidoListado } from '../../models/partido';

@Component({
  selector: 'app-partido-crear',
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './partido-crear.component.html',
  styleUrl: './partido-crear.component.css'
})
export class PartidoCrearComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly canchaService = inject(CanchaService);
  private readonly destroyRef = inject(DestroyRef);
  readonly ciudades = signal<{id: number; nombre: string; provincia?: string}[]>([]);
  readonly cargando = signal(true);
  readonly guardando = signal(false);
  readonly publicado = signal(false);
  readonly errorCiudades = signal('');
  readonly error = signal('');
  readonly errores = signal<Record<string,string>>({});
  readonly modalidades: ModalidadPartido[] = ['FUTBOL_5','FUTBOL_7','FUTBOL_8','FUTBOL_9','FUTBOL_11'];
  readonly hoy = new Intl.DateTimeFormat('sv-SE', {timeZone: 'America/Argentina/Buenos_Aires', year:'numeric', month:'2-digit', day:'2-digit'}).format(new Date());
  titulo = '';
  descripcion = '';
  modalidad: ModalidadPartido = 'FUTBOL_5';
  ciudadId: number | null = null;
  ubicacion = '';
  fecha = this.hoy;
  horaInicio = '';
  horaFin = '';
  cuposTotales: number | null = 10;
  precioPorJugador: number | null = null;
  tipoInscripcion: TipoInscripcionPartido = 'APROBACION';
  organizadorParticipa = true;
  get maxCupos(): number { return Number(this.modalidad.split('_')[1]) * 2; }
  cambiarModalidad(): void { this.cuposTotales = this.maxCupos; }
  ngOnInit(): void { this.cargarCiudades(); }
  cargarCiudades(): void {
    this.cargando.set(true);
    this.errorCiudades.set('');
    this.canchaService.listarCiudades().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: datos => {
        this.ciudades.set([...datos].sort((a,b)=>a.nombre.localeCompare(b.nombre,'es-AR')));
        this.cargando.set(false);
        if (!datos.length) this.errorCiudades.set('No hay ciudades disponibles.');
      },
      error: () => { this.cargando.set(false); this.errorCiudades.set('No pudimos cargar las ciudades.'); }
    });
  }
  publicar(form: NgForm): void {
    if (this.guardando() || this.publicado()) return;
    this.error.set('');
    this.errores.set({});
    if (form.invalid || !this.titulo.trim() || !this.ubicacion.trim() || !this.ciudadId || !this.fecha || this.fecha < this.hoy || !this.horaInicio || !this.horaFin || this.horaFin <= this.horaInicio || this.cuposTotales === null || !Number.isInteger(this.cuposTotales) || this.cuposTotales < 2 || this.cuposTotales > this.maxCupos || (this.precioPorJugador !== null && (!Number.isFinite(this.precioPorJugador) || this.precioPorJugador < 0 || this.precioPorJugador > 9999999999.99 || !/^\d+(\.\d{1,2})?$/.test(String(this.precioPorJugador))))) {
      form.control.markAllAsTouched();
      this.error.set('Revisá los campos obligatorios, horarios, cupos y precio antes de publicar.');
      return;
    }
    this.guardando.set(true);
    const datos = {titulo: this.titulo.trim(), descripcion: this.descripcion.trim() || null, modalidad: this.modalidad, ciudadId: this.ciudadId, ubicacion: this.ubicacion.trim(), fecha: this.fecha, horaInicio: this.horaInicio, horaFin: this.horaFin, cuposTotales: this.cuposTotales, precioPorJugador: this.precioPorJugador, tipoInscripcion: this.tipoInscripcion, organizadorParticipa: this.organizadorParticipa};
    this.http.post<PartidoListado>(`${environment.apiUrl}/partidos`, datos).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.publicado.set(true); this.guardando.set(false); void this.router.navigate(['/partidos']); },
      error: (e: HttpErrorResponse) => {
        this.guardando.set(false);
        const cuerpo = e.error;
        if (e.status === 422 && cuerpo && typeof cuerpo === 'object') {
          const campos: Record<string,string> = {};
          for (const campo of ['titulo','descripcion','modalidad','ciudadId','ubicacion','fecha','horaInicio','horaFin','cuposTotales','precioPorJugador','tipoInscripcion','organizadorParticipa']) {
            if (typeof cuerpo[campo] === 'string') campos[campo] = cuerpo[campo];
          }
          this.errores.set(campos);
          this.error.set('Revisá los campos indicados.');
        } else if (e.status === 400) {
          this.error.set(typeof cuerpo?.message === 'string' ? cuerpo.message : 'Los datos del partido no son válidos.');
        } else if (e.status === 401 || e.status === 403) {
          this.error.set('Tu sesión no permite publicar. Volvé a iniciar sesión.');
        } else {
          this.error.set('No pudimos confirmar la publicación. Revisá el listado antes de volver a intentar.');
        }
      }
    });
  }
}
