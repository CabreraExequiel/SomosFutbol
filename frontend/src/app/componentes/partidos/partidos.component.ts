import {
  Component,
  OnInit,
  OnDestroy,
  ChangeDetectionStrategy,
  inject,
  signal
} from '@angular/core';

import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms'; import { RouterLink } from '@angular/router';
import { Subscription, TimeoutError, timeout } from 'rxjs';

import { PartidoService } from '../../services/partido.service';
import { CanchaService } from '../../services/cancha.service';
import { PartidoInscripcionComponent } from './partido-inscripcion.component';
import type { ResumenCuposPartido } from './partido-inscripcion.component';

import {
  ModalidadPartido,
  PartidoFiltros,
  PartidoListado,
  PartidoPagina
} from '../../models/partido';

interface CiudadListado {
  id: number;
  nombre: string;
  provincia?: string;
}

@Component({
  selector: 'app-partidos',
  imports: [
    CommonModule,
    FormsModule, RouterLink, PartidoInscripcionComponent
  ],
  templateUrl: './partidos.component.html',
  styleUrl: './partidos.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class PartidosComponent implements OnInit, OnDestroy {

  private readonly partidoService = inject(PartidoService);
  private readonly canchaService = inject(CanchaService);

  readonly modalidades: {
    valor: ModalidadPartido;
    etiqueta: string;
  }[] = [
    { valor: 'FUTBOL_5', etiqueta: 'Fútbol 5' },
    { valor: 'FUTBOL_7', etiqueta: 'Fútbol 7' },
    { valor: 'FUTBOL_8', etiqueta: 'Fútbol 8' },
    { valor: 'FUTBOL_9', etiqueta: 'Fútbol 9' },
    { valor: 'FUTBOL_11', etiqueta: 'Fútbol 11' }
  ];

  readonly ciudades = signal<CiudadListado[]>([]);
  readonly cargandoCiudades = signal(true);
  readonly errorCiudades = signal('');

  readonly cargando = signal(true);
  readonly error = signal('');
  readonly resultado = signal<PartidoPagina | null>(null);
  readonly cuposInciertos = signal<ReadonlySet<number>>(new Set());

  ciudadSeleccionada = '';
  modalidadSeleccionada: ModalidadPartido | '' = '';
  fechaDesde = '';

  private filtrosAplicados: PartidoFiltros = {
    pagina: 0,
    tamanio: 20
  };

  private peticion?: Subscription;
  private peticionCiudades?: Subscription;

  ngOnInit(): void {
    this.cargarCiudades();
    this.cargarPagina(0);
  }

  ngOnDestroy(): void {
    this.peticion?.unsubscribe();
    this.peticionCiudades?.unsubscribe();
  }

  cargarCiudades(): void {

    this.peticionCiudades?.unsubscribe();

    this.cargandoCiudades.set(true);
    this.errorCiudades.set('');

    this.peticionCiudades =
      this.canchaService.listarCiudades().subscribe({

        next: (datos: CiudadListado[]) => {

          if (!Array.isArray(datos)) {
            this.ciudades.set([]);
            this.errorCiudades.set(
              'No pudimos interpretar el listado de ciudades.'
            );
          } else {
            this.ciudades.set(
              [...datos].sort(
                (a, b) =>
                  a.nombre.localeCompare(
                    b.nombre,
                    'es-AR'
                  )
              )
            );
          }

          this.cargandoCiudades.set(false);
        },

        error: () => {

          this.errorCiudades.set(
            'No pudimos cargar las ciudades. Podés buscar sin este filtro.'
          );

          this.cargandoCiudades.set(false);
        }
      });
  }

  buscar(): void {

    this.filtrosAplicados = {
      ciudadId: this.ciudadSeleccionada
        ? Number(this.ciudadSeleccionada)
        : undefined,

      modalidad: this.modalidadSeleccionada
        || undefined,

      fechaDesde: this.fechaDesde
        || undefined,

      pagina: 0,
      tamanio: 20
    };

    this.cargarPagina(0);
  }

  limpiarFiltros(): void {

    this.ciudadSeleccionada = '';
    this.modalidadSeleccionada = '';
    this.fechaDesde = '';

    this.buscar();
  }

  actualizar(): void {
    this.cargarPagina(
      this.filtrosAplicados.pagina
    );
  }

  cambiarPagina(pagina: number): void {

    const actual = this.resultado();

    if (
      this.cargando() ||
      !actual ||
      pagina < 0 ||
      pagina >= actual.totalPaginas
    ) {
      return;
    }

    this.cargarPagina(pagina);
  }

  private cargarPagina(pagina: number): void {

    this.peticion?.unsubscribe();

    this.filtrosAplicados = {
      ...this.filtrosAplicados,
      pagina
    };

    this.cargando.set(true);
    this.error.set('');
    this.resultado.set(null);
    this.cuposInciertos.set(new Set());

    this.peticion = this.partidoService
      .listar(this.filtrosAplicados)
      .pipe(timeout({first:20_000}))
      .subscribe({

        next: (datos) => {

          if (
            !datos ||
            !Array.isArray(datos.contenido) ||
            !Number.isInteger(datos.totalPaginas) ||
            !Number.isInteger(datos.totalElementos) ||
            !Number.isInteger(datos.pagina)
          ) {

            this.error.set(
              'La respuesta del servidor no es válida.'
            );

            this.cargando.set(false);
            return;
          }

          this.resultado.set(datos);
          this.cargando.set(false);
        },

        error: (respuesta) => {

          if (respuesta instanceof TimeoutError) {
            this.error.set('El listado de partidos tardó demasiado. Intentá nuevamente.');
          } else if (respuesta.status === 401) {

            this.error.set(
              'Tu sesión venció. Volvé a iniciar sesión.'
            );

          } else if (respuesta.status === 403) {

            this.error.set(
              'No tenés permiso para consultar partidos.'
            );

          } else {

            this.error.set(
              'No pudimos cargar los partidos. Revisá tu conexión e intentá nuevamente.'
            );
          }

          this.cargando.set(false);
        }
      });
  }

  marcarOcupacionIncierta(id: number): void {
    if (!this.resultado()?.contenido.some(p => p.id === id)) return;
    this.cuposInciertos.update(anteriores => new Set([...anteriores, id]));
  }

  // Una consulta privada actualiza exclusivamente los datos publicos de su tarjeta.
  actualizarResumen(resumen: ResumenCuposPartido): void {
    if (!resumen || !this.resultado()?.contenido.some(p => p.id === resumen.partidoId) ||
        !['ABIERTO','COMPLETO','EN_CURSO','FINALIZADO','CANCELADO'].includes(resumen.estadoPartido) ||
        !['DIRECTA','APROBACION'].includes(resumen.tipoInscripcion) ||
        !Number.isSafeInteger(resumen.cuposTotales) || resumen.cuposTotales < 1 ||
        !Number.isSafeInteger(resumen.jugadoresAceptados) || resumen.jugadoresAceptados < 0 ||
        resumen.jugadoresAceptados > resumen.cuposTotales ||
        resumen.cuposDisponibles !== resumen.cuposTotales - resumen.jugadoresAceptados) return;
    this.resultado.update(actual => actual ? {
      ...actual,
      contenido: actual.contenido.map(p => p.id === resumen.partidoId ? {
        ...p,
        estado: resumen.estadoPartido,
        tipoInscripcion: resumen.tipoInscripcion,
        cuposTotales: resumen.cuposTotales,
        jugadoresAceptados: resumen.jugadoresAceptados,
        cuposDisponibles: resumen.cuposDisponibles
      } : p)
    } : null);
    this.cuposInciertos.update(anteriores => {
      const siguientes = new Set(anteriores);
      siguientes.delete(resumen.partidoId);
      return siguientes;
    });
  }

  etiquetaEstadoPartido(partido: PartidoListado): string {
    switch (partido.estado) {
      case 'CANCELADO': return 'Cancelado';
      case 'FINALIZADO': return 'Finalizado';
      case 'EN_CURSO': return 'En curso';
      case 'COMPLETO': return 'Completo';
      default: return this.completo(partido) ? 'Completo' : 'Abierto';
    }
  }

  etiquetaModalidad(modalidad: ModalidadPartido): string {

    return this.modalidades.find(
      item => item.valor === modalidad
    )?.etiqueta ?? modalidad;
  }

  ocupacion(partido: PartidoListado): number {

    if (partido.cuposTotales <= 0) {
      return 0;
    }

    return Math.min(
      100,
      Math.max(
        0,
        partido.jugadoresAceptados
          / partido.cuposTotales * 100
      )
    );
  }

  completo(partido: PartidoListado): boolean {

    return partido.estado === 'COMPLETO'
      || partido.cuposDisponibles <= 0;
  }

  horario(hora: string): string {
    return hora.slice(0, 5);
  }

  get tieneFiltros(): boolean {

    return !!(
      this.filtrosAplicados.ciudadId ||
      this.filtrosAplicados.modalidad ||
      this.filtrosAplicados.fechaDesde
    );
  }
}
