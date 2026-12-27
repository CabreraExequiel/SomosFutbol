import { PartidoCicloService, type AccionPartido } from '../../services/partido-ciclo.service';
import { Component, OnInit, OnDestroy, ChangeDetectionStrategy, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, NgForm } from '@angular/forms';
import { CanchaService } from '../../services/cancha.service';
import { AuthService } from '../../services/auth.service';
import { PartidoParticipantesComponent } from './partido-participantes.component';
import type { ActividadParticipantes, ResumenParticipantes } from './partido-participantes.component';
import { RouterLink } from '@angular/router';
import { Subscription, TimeoutError, timeout } from 'rxjs';
import { PartidoListado, PartidoPagina } from '../../models/partido';
import { PartidoService, PartidoAdministracion, PartidoEditarRequest } from '../../services/partido.service';

@Component({
  selector: 'app-mis-partidos',
  imports: [CommonModule, RouterLink, FormsModule, PartidoParticipantesComponent],
  templateUrl: './mis-partidos.component.html',
  styleUrl: './mis-partidos.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class MisPartidosComponent implements OnInit, OnDestroy {
  private readonly servicio = inject(PartidoService);
  private readonly auth = inject(AuthService);
  private actor: number | null | undefined;
  private sesion?: Subscription;
  private consultaSincronizacion?: Subscription;
  private ultimoResumen: ResumenParticipantes | null = null;
  private readonly versionesConocidas = new Map<number,number>();
  readonly faseParticipantes = signal<'consultando' | 'decidiendo' | 'error' | null>(null);
  readonly administracionDesactualizada = signal(false);
  readonly sincronizandoAdministracion = signal(false);
  readonly errorSincronizacion = signal('');
  readonly cuposInciertos = signal<ReadonlySet<number>>(new Set());
  readonly resultado = signal<PartidoPagina | null>(null);
  readonly cargando = signal(true);
  readonly error = signal('');
  readonly seleccionado = signal<number | null>(null);
  readonly detalle = signal<PartidoAdministracion | null>(null);
  readonly cargandoDetalle = signal(false);
  readonly errorDetalle = signal('');
  private readonly canchaService = inject(CanchaService);
  readonly cancelacion = signal<{id:number; version:number; motivo:string; confirmar:boolean} | null>(null);
  readonly errorCancelacion = signal('');
  readonly bloqueoCancelacion = signal(false);
  readonly borrador = signal<PartidoEditarRequest | null>(null);
  readonly ciudades = signal<{id:number; nombre:string; provincia?:string}[]>([]);
  readonly cargandoCiudades = signal(false);
  readonly errorCiudades = signal('');
  readonly guardando = signal(false);
  readonly conflicto = signal(false);
  readonly errorEdicion = signal('');
  readonly avisoEdicion = signal('');
  readonly modalidades = ['FUTBOL_5','FUTBOL_7','FUTBOL_8','FUTBOL_9','FUTBOL_11'] as const;
  private consultaCiudades?: Subscription;
  private escritura?: Subscription;
  private pagina = 0;
  private consulta?: Subscription;
  private consultaDetalle?: Subscription;
  ngOnInit(): void {
    this.sesion = this.auth.usuario$.subscribe(usuario => {
      const id = usuario?.id ?? null;
      if (id === this.actor) return;
      this.actor = id;
      this.ciclo.set(null);
      this.versionesConocidas.clear();
      this.consulta?.unsubscribe(); this.consultaDetalle?.unsubscribe();
      this.consultaCiudades?.unsubscribe(); this.escritura?.unsubscribe();
      this.guardando.set(false); this.borrador.set(null); this.cancelacion.set(null);
      this.errorEdicion.set(''); this.errorCancelacion.set(''); this.avisoEdicion.set('');
      this.conflicto.set(false); this.bloqueoCancelacion.set(false);
      this.cargandoCiudades.set(false);
      this.faseParticipantes.set(null);
      this.cerrarDetalle();
      this.resultado.set(null); this.cuposInciertos.set(new Set());
      if (id !== null && this.sesionVigente()) this.cargar(0);
      else { this.cargando.set(false); this.error.set('Volvé a iniciar sesión.'); }
    });
  }
  ngOnDestroy(): void {
    clearInterval(this.pulso);
    this.sesion?.unsubscribe(); this.consulta?.unsubscribe(); this.consultaDetalle?.unsubscribe();
    this.consultaSincronizacion?.unsubscribe(); this.consultaCiudades?.unsubscribe(); this.escritura?.unsubscribe();
  }

  private sesionVigente(): boolean {
    return this.actor !== null && this.actor !== undefined && this.auth.getUsuario()?.id === this.actor;
  }

  actualizar(): void { if (!this.guardando() && !this.borrador() && !this.cancelacion() && !this.ciclo() && this.faseParticipantes() !== 'decidiendo' && this.sesionVigente()) this.cargar(this.pagina); }
  cambiarPagina(pagina: number): void {
    const datos = this.resultado();
    if (!this.guardando() && !this.borrador() && !this.cancelacion() && !this.ciclo() && this.faseParticipantes() !== 'decidiendo' && this.sesionVigente() && !this.cargando() && datos && pagina >= 0 && pagina < datos.totalPaginas) this.cargar(pagina);
  }
  private mensaje(status: number): string {
    if (status === 401) return 'Tu sesión venció. Volvé a iniciar sesión.';
    if (status === 403) return 'No tenés permiso para consultar este encuentro.';
    if (status === 404) return 'No encontramos el encuentro solicitado.';
    return 'No pudimos cargar los datos. Revisá tu conexión e intentá nuevamente.';
  }
  private cargar(pagina: number): void {
    this.consulta?.unsubscribe();
    this.cerrarDetalle();
    this.pagina = pagina;
    this.cargando.set(true);
    this.error.set('');
    this.resultado.set(null);
    this.cuposInciertos.set(new Set());
    this.consulta = this.servicio.listarMisPartidos(pagina, 20).pipe(timeout({first:20_000})).subscribe({
      next: datos => {
        if (!this.sesionVigente()) return;
        if (!datos || !Array.isArray(datos.contenido) || !Number.isInteger(datos.totalPaginas) || !Number.isInteger(datos.totalElementos) || datos.pagina !== pagina ||
            !datos.contenido.every(p => this.partidoValido(p) && p.organizadorId === this.actor)) {
          this.error.set('La respuesta del servidor no es válida.');
        } else if (pagina > 0 && pagina >= datos.totalPaginas) {
          this.cargar(Math.max(0, datos.totalPaginas - 1)); return;
        } else { this.resultado.set(datos); }
        this.cargando.set(false);
      },
      error: e => { this.error.set(e instanceof TimeoutError ? 'El listado tardó demasiado. Intentá nuevamente.' : this.mensaje(e.status)); this.cargando.set(false); }
    });
  }
  abrirDetalle(id: number): void {
    if (this.guardando() || this.borrador() || this.cancelacion() || this.ciclo() || this.faseParticipantes() === 'decidiendo' || !this.sesionVigente()) return;
    if (!this.resultado()?.contenido.some(p => p.id === id)) return;
    this.cerrarDetalle();
    this.seleccionado.set(id);
    this.pulso = setInterval(() => this.reloj.update(t => t + 1), 15_000);
    this.cargandoDetalle.set(true);
    this.consultaDetalle = this.servicio.consultarAdministracion(id).pipe(timeout({first:20_000})).subscribe({
      next: datos => {
        if (!this.sesionVigente() || this.seleccionado() !== id) return;
        if (!this.administracionValida(datos,id) || datos.version < this.versionConocida(id)) {
          this.errorDetalle.set('La respuesta del servidor no es válida.');
        } else {
          this.recordarVersion(id,datos.version);
          this.detalle.set(datos);
          this.reemplazarTarjeta(datos.partido);
          this.marcarCupos(id,false);
        }
        this.cargandoDetalle.set(false);
      },
      error: e => { this.errorDetalle.set(e instanceof TimeoutError ? 'La consulta de administración tardó demasiado. Intentá nuevamente.' : this.mensaje(e.status)); this.cargandoDetalle.set(false); }
    });
  }
  cerrarDetalle(): void {
    if (this.guardando() || this.borrador() || this.cancelacion() || this.ciclo() || this.faseParticipantes() === 'decidiendo') return;
    clearInterval(this.pulso);
    this.avisoCiclo.set(''); this.errorCiclo.set('');
    this.consultaDetalle?.unsubscribe();
    this.consultaSincronizacion?.unsubscribe();
    this.ultimoResumen = null;
    this.faseParticipantes.set(null);
    this.administracionDesactualizada.set(false);
    this.sincronizandoAdministracion.set(false);
    this.errorSincronizacion.set('');
    this.seleccionado.set(null); this.detalle.set(null);
    this.errorDetalle.set(''); this.cargandoDetalle.set(false);
  }
  private partidoValido(p: PartidoListado): boolean {
    return !!p && Number.isSafeInteger(p.id) && p.id > 0 &&
      Number.isSafeInteger(p.organizadorId) && p.organizadorId > 0 &&
      ['ABIERTO','COMPLETO','EN_CURSO','FINALIZADO','CANCELADO'].includes(p.estado) &&
      ['DIRECTA','APROBACION'].includes(p.tipoInscripcion) &&
      Number.isSafeInteger(p.cuposTotales) && p.cuposTotales > 0 &&
      Number.isSafeInteger(p.jugadoresAceptados) && p.jugadoresAceptados >= 0 &&
      p.jugadoresAceptados <= p.cuposTotales &&
      p.cuposDisponibles === p.cuposTotales - p.jugadoresAceptados &&
      typeof p.fecha === 'string' && typeof p.horaInicio === 'string' && typeof p.horaFin === 'string' &&
      typeof p.vinculadoAReserva === 'boolean' && typeof p.titulo === 'string' && typeof p.modalidad === 'string';
  }
  private administracionValida(d: PartidoAdministracion, id: number): boolean {
    return !!d && this.partidoValido(d.partido) && d.partido.id === id &&
      d.partido.organizadorId === this.actor &&
      Number.isSafeInteger(d.version) && d.version >= 0 &&
      typeof d.puedeEditar === 'boolean' && typeof d.puedeCancelar === 'boolean';
  }
  private coincide(r: ResumenParticipantes, p: PartidoListado): boolean {
    return r.partidoId === p.id && r.estadoPartido === p.estado && r.tipoInscripcion === p.tipoInscripcion &&
      r.cuposTotales === p.cuposTotales && r.jugadoresAceptados === p.jugadoresAceptados &&
      r.cuposDisponibles === p.cuposDisponibles;
  }
  private reemplazarTarjeta(p: PartidoListado): void {
    this.resultado.update(actual => actual ? {...actual,contenido:actual.contenido.map(x => x.id === p.id ? p : x)} : null);
  }
  private marcarCupos(id: number, inciertos: boolean): void {
    this.cuposInciertos.update(actual => {
      const siguiente = new Set(actual);
      if (inciertos) siguiente.add(id); else siguiente.delete(id);
      return siguiente;
    });
  }

  private versionConocida(id: number): number { return this.versionesConocidas.get(id) ?? -1; }
  private recordarVersion(id: number, version: number): void {
    if (Number.isSafeInteger(version) && version >= 0 && version > this.versionConocida(id)) {
      this.versionesConocidas.set(id,version);
    }
  }

  actividadParticipantes(evento: ActividadParticipantes): void {
    if (!evento || this.seleccionado() !== evento.partidoId ||
        this.detalle()?.partido.id !== evento.partidoId || !this.sesionVigente() ||
        this.borrador() || this.cancelacion() || this.ciclo() || this.guardando()) return;
    if (typeof evento.versionMinima === 'number') this.recordarVersion(evento.partidoId,evento.versionMinima);
    if (evento.fase === 'cerrado') {
      this.faseParticipantes.set(null);
      if (this.administracionDesactualizada()) this.sincronizarAdministracion();
      return;
    }
    if (!['consultando','decidiendo','error'].includes(evento.fase)) return;
    this.consultaSincronizacion?.unsubscribe();
    this.sincronizandoAdministracion.set(false);
    this.errorSincronizacion.set('');
    this.faseParticipantes.set(evento.fase);
    this.administracionDesactualizada.set(true);
    this.marcarCupos(evento.partidoId,true);
  }

  recibirResumenParticipantes(r: ResumenParticipantes): void {
    const d = this.detalle();
    if (!d || !r || this.seleccionado() !== r.partidoId || d.partido.id !== r.partidoId ||
        !this.sesionVigente() || this.faseParticipantes() !== 'consultando' ||
        this.guardando() || this.borrador() || this.cancelacion() || this.ciclo()) return;
    const p: PartidoListado = {...d.partido, estado:r.estadoPartido,tipoInscripcion:r.tipoInscripcion,
      cuposTotales:r.cuposTotales,jugadoresAceptados:r.jugadoresAceptados,cuposDisponibles:r.cuposDisponibles};
    const minimo = Math.max(d.version,this.ultimoResumen?.version ?? -1,this.versionConocida(r.partidoId));
    if (!this.partidoValido(p) || !Number.isSafeInteger(r.version) || r.version < minimo ||
        !Number.isSafeInteger(r.solicitudesPendientes) || r.solicitudesPendientes < 0 ||
        (this.ultimoResumen?.version === r.version && !this.coincide(this.ultimoResumen,p))) {
      this.consultaSincronizacion?.unsubscribe();
      this.sincronizandoAdministracion.set(false);
      this.faseParticipantes.set('error');
      this.administracionDesactualizada.set(true);
      this.errorSincronizacion.set('No pudimos verificar los datos de participantes. Consultá nuevamente.');
      this.marcarCupos(r.partidoId,true);
      return;
    }
    this.consultaSincronizacion?.unsubscribe();
    this.sincronizandoAdministracion.set(false);
    this.recordarVersion(r.partidoId,r.version);
    this.ultimoResumen = r;
    this.faseParticipantes.set(null);
    this.administracionDesactualizada.set(true);
    // Actualizar solo los campos conocidos de la tarjeta, no la versión ni los permisos del detalle.
    this.resultado.update(actual => actual ? {...actual,contenido:actual.contenido.map(x => x.id === p.id ? {
      ...x,estado:p.estado,tipoInscripcion:p.tipoInscripcion,cuposTotales:p.cuposTotales,
      jugadoresAceptados:p.jugadoresAceptados,cuposDisponibles:p.cuposDisponibles
    } : x)} : null);
    this.marcarCupos(r.partidoId,false);
    this.sincronizarAdministracion();
  }

  sincronizarAdministracion(): void {
    const d = this.detalle(), id = this.seleccionado(), fase = this.faseParticipantes();
    if (!d || id === null || d.partido.id !== id || !this.sesionVigente() ||
        this.guardando() || this.borrador() || this.cancelacion() || this.ciclo() ||
        fase === 'decidiendo' || fase === 'consultando' || this.sincronizandoAdministracion()) return;
    const previo = this.ultimoResumen, minimo = Math.max(d.version,previo?.version ?? -1,this.versionConocida(id));
    this.consultaSincronizacion?.unsubscribe();
    this.administracionDesactualizada.set(true);
    this.sincronizandoAdministracion.set(true);
    this.errorSincronizacion.set('');
    this.consultaSincronizacion = this.servicio.consultarAdministracion(id).pipe(timeout({first:20_000})).subscribe({
      next: respuesta => {
        if (!this.sesionVigente() || this.seleccionado() !== id) return;
        this.sincronizandoAdministracion.set(false);
        if (!this.administracionValida(respuesta,id) || respuesta.version < minimo ||
            (previo && respuesta.version === previo.version && !this.coincide(previo,respuesta.partido))) {
          this.errorSincronizacion.set('La administración no coincide con el estado consultado. Volvé a actualizar.');
          return;
        }
        this.recordarVersion(id,respuesta.version);
        this.detalle.set(respuesta);
        this.reemplazarTarjeta(respuesta.partido);
        this.marcarCupos(id,false);
        if (previo && respuesta.version > previo.version) this.ultimoResumen = null;
        this.faseParticipantes.set(null);
        this.administracionDesactualizada.set(false);
      },
      error: e => {
        if (!this.sesionVigente() || this.seleccionado() !== id) return;
        this.sincronizandoAdministracion.set(false);
        if ([401,403,404].includes(e.status)) {
          this.detalle.set(null);
          this.errorDetalle.set(this.mensaje(e.status));
          this.marcarCupos(id,true);
        } else {
          this.errorSincronizacion.set(e instanceof TimeoutError ? 'La actualización de permisos tardó demasiado. Consultá nuevamente.' : 'No pudimos actualizar los permisos. Consultá nuevamente antes de editar o cancelar.');
        }
      }
    });
  }

  administracionLista(): boolean {
    return this.detalle() !== null && !this.administracionDesactualizada() && !this.sincronizandoAdministracion() && this.faseParticipantes() === null;
  }

  iniciarEdicion(): void {
    const d = this.detalle();
    if (!d?.puedeEditar || !this.administracionLista() || !this.sesionVigente() || this.guardando() || this.borrador() || this.cancelacion() || this.ciclo()) return;
    const p = d.partido;
    this.borrador.set({version:d.version, titulo:p.titulo, descripcion:p.descripcion,
      modalidad:p.modalidad, ciudadId:p.ciudadId, ubicacion:p.ubicacion, fecha:p.fecha,
      horaInicio:p.horaInicio.slice(0,5), horaFin:p.horaFin.slice(0,5), cuposTotales:p.cuposTotales,
      precioPorJugador:p.precioPorJugador, tipoInscripcion:p.tipoInscripcion});
    this.errorEdicion.set(''); this.conflicto.set(false); this.avisoEdicion.set('');
    this.cargarCiudadesEdicion();
  }
  cargarCiudadesEdicion(): void {
    this.consultaCiudades?.unsubscribe(); this.cargandoCiudades.set(true); this.errorCiudades.set('');
    this.consultaCiudades = this.canchaService.listarCiudades().subscribe({
      next: datos => { this.ciudades.set(Array.isArray(datos) ? [...datos].sort((a,b)=>a.nombre.localeCompare(b.nombre,'es-AR')) : []); this.cargandoCiudades.set(false); if (!this.ciudades().length) this.errorCiudades.set('No hay ciudades disponibles.'); },
      error: () => { this.ciudades.set([]); this.cargandoCiudades.set(false); this.errorCiudades.set('No pudimos cargar las ciudades.'); }
    });
  }
  salirEdicion(): void {
    if (this.guardando()) return;
    this.borrador.set(null); this.conflicto.set(false); this.errorEdicion.set('');
    this.consultaCiudades?.unsubscribe(); this.cargandoCiudades.set(false);
  }
  recargarEdicion(): void {
    const id = this.seleccionado();
    if (this.guardando() || id === null) return;
    this.salirEdicion(); this.abrirDetalle(id);
  }
  guardarEdicion(form: NgForm): void {
    const b = this.borrador(), d = this.detalle();
    if (!b || !d?.puedeEditar || !this.administracionLista() || !this.sesionVigente() || this.guardando() || this.conflicto() || this.cargandoCiudades() || this.errorCiudades()) return;
    const max = Number(b.modalidad.split('_')[1])*2;
    if (form.invalid || !b.titulo.trim() || !b.ubicacion.trim() || !this.ciudades().some(c=>c.id===b.ciudadId) || !b.fecha || !b.horaInicio || !b.horaFin || b.horaFin<=b.horaInicio || !Number.isInteger(b.cuposTotales) || b.cuposTotales < Math.max(2,d.partido.jugadoresAceptados) || b.cuposTotales > max || (b.precioPorJugador !== null && (!Number.isFinite(b.precioPorJugador) || b.precioPorJugador<0 || b.precioPorJugador>9999999999.99 || !/^\d+(\.\d{1,2})?$/.test(String(b.precioPorJugador))))) {
      form.control.markAllAsTouched(); this.errorEdicion.set('Revisá los datos, horarios, cupos y precio.'); return;
    }
    this.guardando.set(true); this.errorEdicion.set('');
    const datos: PartidoEditarRequest = {...b, version:d.version, titulo:b.titulo.trim(), ubicacion:b.ubicacion.trim(), descripcion:b.descripcion?.trim() || null};
    this.escritura = this.servicio.editarPartido(d.partido.id,datos).subscribe({
      next: r => {
        this.guardando.set(false);
        if (!r || r.partido?.id !== d.partido.id || !Number.isSafeInteger(r.version)) { this.conflicto.set(true); this.errorEdicion.set('No pudimos verificar la respuesta. Consultá el estado actualizado antes de volver a editar.'); return; }
        this.recordarVersion(d.partido.id,r.version);
        this.salirEdicion(); this.avisoEdicion.set('Cambios guardados correctamente.'); this.cargar(this.pagina);
      },
      error: e => {
        this.guardando.set(false);
        if (e.status === 409 || e.status === 0 || e.status >= 500 || e.status === 401 || e.status === 403 || e.status === 404) this.conflicto.set(true);
        const mensaje = typeof e.error?.message === 'string' ? e.error.message : '';
        this.errorEdicion.set(e.status===409 ? 'Conflicto: '+(mensaje || 'El encuentro cambió o ya no admite edición.')+' Consultá los datos actualizados antes de continuar.' : e.status===422 || e.status===400 ? (mensaje || 'Revisá los datos ingresados.') : 'No pudimos confirmar la modificación. Consultá el encuentro antes de volver a intentar.');
      }
    });
  }
  iniciarCancelacion(): void {
    const d = this.detalle();
    if (!d?.puedeCancelar || !this.administracionLista() || !this.sesionVigente() || this.guardando() || this.borrador() || this.cancelacion() || this.ciclo()) return;
    this.cancelacion.set({id:d.partido.id, version:d.version, motivo:'', confirmar:false});
    this.errorCancelacion.set(''); this.bloqueoCancelacion.set(false); this.avisoEdicion.set('');
  }
  salirCancelacion(): void {
    if (this.guardando()) return;
    const requiereConsulta = this.bloqueoCancelacion();
    const id = this.seleccionado();
    this.cancelacion.set(null); this.errorCancelacion.set(''); this.bloqueoCancelacion.set(false);
    if (requiereConsulta && id !== null) this.abrirDetalle(id);
  }
  confirmarCancelacion(form: NgForm): void {
    const b = this.cancelacion(), d = this.detalle();
    if (!b || !d?.puedeCancelar || !this.administracionLista() || !this.sesionVigente() || b.id !== d.partido.id || b.version !== d.version || this.guardando() || this.borrador() || this.bloqueoCancelacion()) return;
    if (form.invalid || b.confirmar !== true || b.motivo.length > 500) {
      form.control.markAllAsTouched(); this.errorCancelacion.set('Confirmá la cancelación y revisá el motivo.'); return;
    }
    this.guardando.set(true); this.errorCancelacion.set('');
    this.escritura = this.servicio.cancelarPartido(b.id, {version:b.version, confirmar:true, motivo:b.motivo.trim() || null}).subscribe({
      next: r => {
        this.guardando.set(false);
        if (!r || r.partido?.id !== b.id || r.partido.estado !== 'CANCELADO' || r.version !== b.version+1 || r.puedeEditar !== false || r.puedeCancelar !== false) {
          this.bloqueoCancelacion.set(true); this.errorCancelacion.set('No pudimos verificar la respuesta. Consultá el estado actual antes de continuar.'); return;
        }
        this.recordarVersion(b.id,r.version);
        this.salirCancelacion(); this.avisoEdicion.set('Partido cancelado correctamente.'); this.cargar(this.pagina);
      },
      error: e => {
        this.guardando.set(false);
        const validacion = e.status === 400 || e.status === 422;
        this.bloqueoCancelacion.set(!validacion);
        this.errorCancelacion.set(e.status === 409 ? 'El encuentro cambió o ya no admite cancelación. Consultá los datos actuales.' : validacion ? 'Revisá la confirmación y el motivo.' : 'No pudimos confirmar la cancelación. Consultá el estado actual antes de volver a intentar.');
      }
    });
  }
  private readonly cicloApi = inject(PartidoCicloService);
  readonly ciclo = signal<{ id: number; version: number; accion: AccionPartido; confirmado: boolean } | null>(null);
  readonly errorCiclo = signal('');
  readonly avisoCiclo = signal('');
  private readonly reloj = signal(0);
  private pulso?: ReturnType<typeof setInterval>;
  private readonly formatoLocal = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Argentina/Buenos_Aires', year: 'numeric', month: '2-digit',
    day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23'
  });

  private ahoraLocal(): string {
    const partes = this.formatoLocal.formatToParts(new Date());
    const v = Object.fromEntries(partes.map(x => [x.type, x.value]));
    return `${v['year']}-${v['month']}-${v['day']}T${v['hour']}:${v['minute']}:${v['second']}`;
  }

  private hora(valor: string): string {
    return valor.length === 5 ? valor + ':00' : valor.slice(0, 8);
  }

  // El reloj de la pantalla es orientativo. La API verifica horario, estado, permisos y versión.
  accionDisponible(): AccionPartido | null {
    this.reloj();
    const d = this.detalle();
    if (!d || !this.sesionVigente() || !this.administracionLista() || this.guardando() ||
        this.borrador() || this.cancelacion() || this.errorCiclo() ||
        this.seleccionado() !== d.partido.id || this.cuposInciertos().has(d.partido.id) ||
        !this.administracionValida(d, d.partido.id) || d.version < this.versionConocida(d.partido.id)) return null;
    const p = d.partido;
    const horaValida = /^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?$/;
    if (p.vinculadoAReserva || !/^\d{4}-\d{2}-\d{2}$/.test(p.fecha) ||
        !horaValida.test(p.horaInicio) || !horaValida.test(p.horaFin)) return null;
    const ahora = this.ahoraLocal();
    if (ahora < p.fecha + 'T' + this.hora(p.horaInicio)) return null;
    if (p.estado === 'EN_CURSO') return 'finalizar';
    if (ahora >= p.fecha + 'T' + this.hora(p.horaFin)) return null;
    return (p.estado === 'ABIERTO' && p.cuposDisponibles > 0) ||
           (p.estado === 'COMPLETO' && p.cuposDisponibles === 0) ? 'iniciar' : null;
  }

  prepararCiclo(accion: AccionPartido): void {
    const d = this.detalle();
    if (!d || this.ciclo() || this.accionDisponible() !== accion) return;
    this.avisoCiclo.set('');
    this.avisoEdicion.set('');
    this.ciclo.set({id: d.partido.id, version: d.version, accion, confirmado: false});
  }

  salirCiclo(): void {
    if (this.guardando()) return;
    const c = this.ciclo();
    this.ciclo.set(null);
    if (c && this.errorCiclo()) this.abrirDetalle(c.id);
  }

  confirmarCiclo(): void {
    const c = this.ciclo(), d = this.detalle();
    if (!c || !d || !c.confirmado || this.guardando() || this.errorCiclo() || !this.sesionVigente()) return;
    if (d.version !== c.version || d.partido.id !== c.id || this.accionDisponible() !== c.accion) {
      this.errorCiclo.set('Cambió el horario o el estado del partido. Consultá el detalle actualizado.');
      return;
    }
    this.guardando.set(true);
    const vigente = () => this.sesionVigente() && this.ciclo() === c && this.seleccionado() === c.id;
    const error = (texto: string) => {
      this.guardando.set(false);
      this.marcarCupos(c.id, true);
      this.errorCiclo.set(texto);
    };
    this.escritura = this.cicloApi.confirmar(c.id, c.accion, c.version).pipe(timeout({first: 20_000})).subscribe({
      next: r => {
        if (!vigente()) return;
        const inicio = c.accion === 'iniciar';
        if (!this.administracionValida(r, c.id) || r.version !== c.version + 1 ||
            r.partido.estado !== (inicio ? 'EN_CURSO' : 'FINALIZADO') ||
            r.partido.vinculadoAReserva || r.partido.tipoInscripcion !== d.partido.tipoInscripcion ||
            r.puedeEditar || r.puedeCancelar ||
            r.partido.cuposTotales !== d.partido.cuposTotales ||
            r.partido.jugadoresAceptados !== d.partido.jugadoresAceptados) {
          error('No pudimos verificar la respuesta. Consultá el estado del partido antes de continuar.');
          return;
        }
        this.guardando.set(false);
        this.ciclo.set(null);
        const p = r.partido;
        this.ultimoResumen = {
          partidoId: p.id, version: r.version, estadoPartido: p.estado, tipoInscripcion: p.tipoInscripcion,
          cuposTotales: p.cuposTotales, jugadoresAceptados: p.jugadoresAceptados,
          cuposDisponibles: p.cuposDisponibles, solicitudesPendientes: 0
        };
        this.recordarVersion(c.id, r.version);
        this.detalle.set(r);
        this.reemplazarTarjeta(r.partido);
        this.marcarCupos(c.id, false);
        this.avisoCiclo.set(inicio ? 'Partido iniciado. Las inscripciones están cerradas.' : 'Partido finalizado.');
        this.sincronizarAdministracion();
      },
      error: e => {
        if (!vigente()) return;
        if ([401,403,404].includes(e.status)) {
          this.guardando.set(false);
          this.ciclo.set(null);
          this.cerrarDetalle();
          this.resultado.set(null);
          this.error.set(this.mensaje(e.status));
          return;
        }
        error(e.status === 409 ? 'El partido cambió o ya no admite esta acción. Revisá el estado y el horario.' :
          [400,422].includes(e.status) ? 'El servidor rechazó la confirmación. Volvé a consultar el detalle.' :
          'No sabemos si se guardó el cambio. Consultá el estado antes de volver a intentarlo.');
      }
    });
  }

  horarioSuperado(p: PartidoListado): boolean {
    return p.fecha + 'T' + this.hora(p.horaInicio) <= this.ahoraLocal();
  }
  estado(p: PartidoListado): string {
    return ({ABIERTO:'Abierto', COMPLETO:'Completo', EN_CURSO:'En curso', FINALIZADO:'Finalizado', CANCELADO:'Cancelado'})[p.estado] ?? p.estado;
  }
  ocupacion(p: PartidoListado): number { return p.cuposTotales > 0 ? Math.max(0, Math.min(100, p.jugadoresAceptados / p.cuposTotales * 100)) : 0; }
}
