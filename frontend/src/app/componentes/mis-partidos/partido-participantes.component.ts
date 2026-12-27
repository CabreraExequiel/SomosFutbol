import {
  ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges, OnDestroy, OnInit, Output, SimpleChanges,
  inject, signal
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { Subscription, TimeoutError, timeout } from 'rxjs';

import { AuthService } from '../../services/auth.service';
import { PartidoParticipanteService } from '../../services/partido-participante.service';
import type {
  EstadoParticipante, PartidoParticipanteGestionResponse, PartidoParticipanteListadoResponse,
  PartidoParticipantePaginaResponse, PosicionJugador
} from '../../models/partido-participante';
import type { EstadoPartido, PartidoListado } from '../../models/partido';

export type ResumenParticipantes = Pick<PartidoParticipantePaginaResponse,
  'partidoId' | 'version' | 'estadoPartido' | 'tipoInscripcion' | 'cuposTotales' |
  'jugadoresAceptados' | 'solicitudesPendientes' | 'cuposDisponibles'>;
export interface ActividadParticipantes {
  partidoId: number;
  fase: 'consultando' | 'decidiendo' | 'error' | 'cerrado';
  versionMinima?: number;
}

type Decision = 'aceptar' | 'rechazar' | 'expulsar';
type CondicionesPartido = Pick<PartidoListado, 'id' | 'organizadorId' | 'fecha' | 'horaInicio' | 'vinculadoAReserva'>;
interface ConfirmacionDecision {
  accion: Decision;
  participanteId: number;
  usuarioId: number;
  version: number;
}

@Component({
  selector: 'app-partido-participantes',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (puedeConsultar()) {
      <section class="participantes" aria-label="Participantes del partido">
        <button type="button" class="secondary-button participantes-abrir"
          [attr.aria-expanded]="abierto()" [disabled]="decidiendo()" (click)="alternar()">
          {{ abierto() ? 'Ocultar participantes' : 'Ver participantes' }}
        </button>
        @if (abierto()) {
          <h3>Participantes</h3>
          <div class="participantes-filtros">
            <label>
              <span>Estado de participación</span>
              <select (change)="seleccionarFiltro($event)" [disabled]="cargando() || decidiendo()">
                @for (opcion of estados; track opcion.valor) {
                  <option [value]="opcion.valor" [selected]="filtro() === opcion.valor">{{ opcion.etiqueta }}</option>
                }
              </select>
            </label>
            <button type="button" class="secondary-button participantes-refrescar"
              (click)="actualizar()" [disabled]="cargando() || decidiendo()">Actualizar</button>
          </div>
          @if (aviso()) {
            <p class="participantes-aviso" role="status">{{ aviso() }}</p>
          }
          @if (decidiendo()) {
            <p role="status">Procesando decisión...</p>
          } @else if (cargando()) {
            <p role="status">Consultando participantes...</p>
          } @else if (error()) {
            <p class="participantes-error" role="alert">{{ error() }}</p>
            <button type="button" class="secondary-button participantes-reintentar" (click)="actualizar()">Reintentar consulta</button>
          } @else if (resultado(); as datos) {
            @if (administracionPendiente) {
              <p role="status">Decisiones pausadas hasta actualizar los permisos del partido.</p>
            }
            <p class="participantes-estado">
              {{ etiquetaPartido(datos.estadoPartido) }} ·
              {{ datos.tipoInscripcion === 'DIRECTA' ? 'Inscripción directa' : 'Con aprobación' }}
            </p>
            <dl class="participantes-resumen" aria-label="Totales del partido">
              <div><dt>Aceptados</dt><dd>{{ datos.jugadoresAceptados }}/{{ datos.cuposTotales }}</dd></div>
              <div><dt>Pendientes</dt><dd>{{ datos.solicitudesPendientes }}</dd></div>
              <div><dt>Cupos registrados</dt><dd>{{ datos.cuposDisponibles }}</dd></div>
            </dl>
            <p class="participantes-coincidencias" aria-live="polite">
              {{ datos.totalElementos }} {{ datos.totalElementos === 1 ? 'participante' : 'participantes' }}
              {{ filtro() ? 'con este estado' : 'en el historial' }}
            </p>
            @if (!datos.contenido.length) {
              <p class="participantes-vacio">
                {{ filtro() ? 'No hay participantes con este estado.' : 'Todavía no hay participantes registrados.' }}
              </p>
            } @else {
              <ul class="participantes-listado">
                @for (p of datos.contenido; track p.participanteId) {
                  <li class="participante-fila">
                    <div class="participante-datos">
                      <strong>{{ p.nombre || 'Jugador' }}</strong>
                      @if (p.organizador) { <small>Organizador</small> }
                      <small>{{ etiquetaPosicion(p.posicionPreferida) }}</small>
                    </div>
                    <span class="participante-estado"
                      [class.estado-aceptado]="p.estado === 'ACEPTADO'"
                      [class.estado-pendiente]="p.estado === 'PENDIENTE'">
                      {{ etiquetaParticipante(p.estado) }}
                    </span>
                    <small class="participante-fecha">Registro: {{ p.createdAt | date:'dd/MM/yyyy HH:mm' }}</small>
                    <small class="participante-fecha">Actualizado: {{ p.updatedAt | date:'dd/MM/yyyy HH:mm' }}</small>
                    @if (confirmacion()?.participanteId === p.participanteId) {
                      <div class="participante-decision" role="group" aria-label="Confirmar decisión">
                        <p>¿Confirmás {{ confirmacion()?.accion }} a {{ p.nombre || 'este jugador' }}?</p>
                        @if (confirmacion()?.accion === 'expulsar') {
                          <p>Se liberará su cupo y no podrá volver a inscribirse en este partido.</p>
                        }
                        <div class="decision-botones">
                          <button type="button" class="decision-confirmar" [class.decision-expulsar-confirmar]="confirmacion()?.accion === 'expulsar'" (click)="confirmarDecision()">Confirmar {{ confirmacion()?.accion === 'aceptar' ? 'aceptación' : confirmacion()?.accion === 'rechazar' ? 'rechazo' : 'expulsión' }}</button>
                          <button type="button" class="secondary-button decision-cancelar" (click)="cancelarDecision()">Volver</button>
                        </div>
                      </div>
                    } @else if (puedeDecidir(p, 'aceptar') || puedeDecidir(p, 'rechazar') || puedeDecidir(p, 'expulsar')) {
                      <div class="decision-botones participante-decision">
                        @if (puedeDecidir(p, 'aceptar')) {
                          <button type="button" class="decision-aceptar" [disabled]="!!confirmacion()" (click)="prepararDecision(p.participanteId, 'aceptar')">Aceptar</button>
                        }
                        @if (puedeDecidir(p, 'rechazar')) {
                          <button type="button" class="decision-rechazar" [disabled]="!!confirmacion()" (click)="prepararDecision(p.participanteId, 'rechazar')">Rechazar</button>
                        }
                        @if (puedeDecidir(p, 'expulsar')) {
                          <button type="button" class="decision-expulsar" [disabled]="!!confirmacion()" (click)="prepararDecision(p.participanteId, 'expulsar')">Expulsar</button>
                        }
                      </div>
                    }
                  </li>
                }
              </ul>
            }
            @if (datos.totalPaginas > 1 || datos.pagina > 0) {
              <nav class="participantes-paginacion" aria-label="Paginación de participantes">
                <button class="secondary-button anterior" type="button" (click)="cambiarPagina(datos.pagina - 1)"
                  [disabled]="datos.primera || cargando()">Anterior</button>
                <span>Página {{ datos.pagina + 1 }} de {{ datos.totalPaginas || 1 }}</span>
                <button class="secondary-button siguiente" type="button" (click)="cambiarPagina(datos.pagina + 1)"
                  [disabled]="datos.ultima || cargando()">Siguiente</button>
              </nav>
            }
          }
        }
      </section>
    }
  `,
  styles: [`
    :host { display:block; min-width:0; }
    .participantes { display:grid; gap:12px; padding-top:14px; margin-top:14px; border-top:1px solid var(--borde, #e2e8f0); }
    .participantes h3,.participantes p,.participantes dl,.participantes dd { margin:0; }
    .participantes button { min-height:44px; white-space:normal; }
    .participantes-filtros { display:flex; flex-wrap:wrap; gap:10px; align-items:end; }
    .participantes-filtros label { display:grid; gap:6px; flex:1 1 160px; min-width:0; font-weight:600; font-size:.85rem; }
    .participantes-filtros select { box-sizing:border-box; width:100%; min-height:44px; border:1px solid var(--borde, #e2e8f0); border-radius:8px; padding:8px; background:white; color:#0f172a; font:inherit; }
    .participantes-estado,.participantes-coincidencias,.participantes-vacio { font-size:.85rem; color:#475569; }
    .participantes-resumen { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:8px; }
    .participantes-resumen div { padding:10px; background:#f8fafc; border:1px solid #e2e8f0; border-radius:9px; min-width:0; overflow-wrap:anywhere; }
    .participantes-resumen dt { color:#475569; font-size:.75rem; }
    .participantes-resumen dd { color:#0f172a; font-size:1rem; font-weight:700; margin-top:4px; }
    .participantes-listado { list-style:none; padding:0; margin:0; display:grid; gap:8px; }
    .participante-fila { display:grid; grid-template-columns:minmax(0,1fr) auto; gap:5px 8px; align-items:start; padding:12px; border:1px solid #e2e8f0; border-radius:9px; min-width:0; }
    .participante-datos { display:grid; gap:3px; min-width:0; overflow-wrap:anywhere; color:#0f172a; }
    .participante-datos small,.participante-fecha { color:#475569; font-size:.76rem; }
    .participante-fecha { grid-column:1/-1; overflow-wrap:anywhere; }
    .participante-estado { background:#f1f5f9; color:#334155; font-size:.75rem; font-weight:650; padding:6px 8px; border-radius:7px; }
    .participante-estado.estado-aceptado { background:#dcfce7; color:#166534; }
    .participante-estado.estado-pendiente { background:#fef3c7; color:#92400e; }
    .participantes-error { background:#fef2f2; color:#991b1b; padding:9px; border-radius:7px; font-size:.85rem; }
    .participantes-aviso { background:#ecfdf5; color:#166534; padding:9px; border-radius:7px; font-size:.85rem; }
    .participante-decision { grid-column:1/-1; display:grid; gap:8px; font-size:.85rem; padding-top:6px; }
    .decision-botones { display:flex; flex-wrap:wrap; gap:8px; }
    .decision-botones button { border:1px solid #cbd5e1; border-radius:8px; padding:8px 14px; font:inherit; font-weight:650; cursor:pointer; }
    .decision-aceptar,.decision-confirmar { background:#166534; color:#fff; }
    .decision-expulsar-confirmar { background:#991b1b; color:white; }
    .decision-rechazar,.decision-expulsar { background:#fff; color:#991b1b; border-color:#fecaca!important; }
    .decision-botones button:disabled { opacity:.5; cursor:not-allowed; }
    .participantes-paginacion { display:flex; align-items:center; justify-content:center; flex-wrap:wrap; gap:8px; font-size:.8rem; }
    @media (max-width:420px) { .participantes-resumen { grid-template-columns:1fr; } .participante-fila { grid-template-columns:1fr; } .participante-estado { justify-self:start; } }
  `]
})
export class PartidoParticipantesComponent implements OnInit, OnChanges, OnDestroy {
  @Input({ required: true }) partidoId = 0;
  @Input({ required: true }) organizadorId = 0;
  @Input() condiciones: CondicionesPartido | null = null;
  @Input() versionAdministracion: number | null = null;
  @Input() administracionPendiente = false;
  @Output() readonly resumen = new EventEmitter<ResumenParticipantes>();
  @Output() readonly actividad = new EventEmitter<ActividadParticipantes>();

  private readonly auth = inject(AuthService);
  private readonly servicio = inject(PartidoParticipanteService);
  private sesion?: Subscription;
  private peticion?: Subscription;
  private generacion = 0;
  private versionMinima = -1;
  private resumenVerificado: ResumenParticipantes | null = null;
  private decisionVerificada: PartidoParticipanteGestionResponse | null = null;
  private pagina = 0;
  private readonly tamanio = 20;
  readonly actor = signal<number | null>(null);

  readonly abierto = signal(false);
  readonly filtro = signal<EstadoParticipante | ''>('');
  readonly resultado = signal<PartidoParticipantePaginaResponse | null>(null);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly aviso = signal('');
  readonly decidiendo = signal(false);
  readonly confirmacion = signal<ConfirmacionDecision | null>(null);
  readonly estados: ReadonlyArray<{ valor: EstadoParticipante | ''; etiqueta: string }> = [
    { valor: '', etiqueta: 'Todos' }, { valor:'PENDIENTE', etiqueta:'Pendientes' },
    { valor:'ACEPTADO', etiqueta:'Aceptados' }, { valor:'RECHAZADO', etiqueta:'Rechazados' },
    { valor:'RETIRADO', etiqueta:'Retirados' }, { valor:'EXPULSADO', etiqueta:'Expulsados' }
  ];

  ngOnInit(): void {
    this.sesion = this.auth.usuario$.subscribe(usuario => {
      const id = usuario?.id ?? null;
      if (this.actor() !== id) {
        this.actor.set(id);
        this.reiniciarConocimiento();
        this.cerrar();
      }
    });
  }
  ngOnChanges(cambios: SimpleChanges): void {
    if (cambios['partidoId'] || cambios['organizadorId']) { this.reiniciarConocimiento(); this.cerrar(); return; }
    const cambio = cambios['condiciones'];
    if (cambio) {
      const antes = cambio.previousValue as CondicionesPartido | null | undefined;
      const ahora = cambio.currentValue as CondicionesPartido | null | undefined;
      if (!antes || !ahora || antes.id !== ahora.id || antes.organizadorId !== ahora.organizadorId ||
          antes.fecha !== ahora.fecha || antes.horaInicio !== ahora.horaInicio ||
          antes.vinculadoAReserva !== ahora.vinculadoAReserva) {
        this.cerrar();
        return;
      }
    }
    // Un GET de administración más reciente deja las filas anteriores sin validez.
    const datos = this.resultado(), version = this.versionAdministracion;
    if (version !== null) this.descartarDecisionAnterior(version);
    if (datos && version !== null && datos.version < version) {
      this.confirmacion.set(null);
      this.resultado.set(null);
      this.error.set('El partido cambió. Actualizá los participantes.');
    }
    if (this.administracionPendiente) this.confirmacion.set(null);
  }
  ngOnDestroy(): void { this.sesion?.unsubscribe(); this.cerrar(); }

  puedeConsultar(): boolean {
    return Number.isSafeInteger(this.partidoId) && this.partidoId > 0 &&
      Number.isSafeInteger(this.organizadorId) && this.organizadorId > 0 &&
      this.actor() === this.organizadorId;
  }

  alternar(): void {
    if (this.decidiendo()) return;
    if (this.abierto()) { this.cerrar(); this.notificar('cerrado'); return; }
    if (!this.puedeConsultar() || this.auth.getUsuario()?.id !== this.organizadorId) return;
    this.abierto.set(true);
    this.cargar(0);
  }

  private reiniciarConocimiento(): void {
    this.versionMinima = -1;
    this.resumenVerificado = null;
    this.decisionVerificada = null;
  }

  private descartarDecisionAnterior(version: number): void {
    // Un listado filtrado puede omitir al jugador. El aviso solo corresponde
    // a la versión de la decisión, incluso si una lectura posterior falló.
    if (this.decisionVerificada && version > this.decisionVerificada.version) {
      this.decisionVerificada = null;
      this.aviso.set('');
    }
  }

  private notificar(fase: ActividadParticipantes['fase']): void {
    this.actividad.emit({partidoId:this.partidoId, fase, ...(this.versionMinima >= 0 ? {versionMinima:this.versionMinima} : {})});
  }

  private cerrar(): void {
    this.generacion++;
    this.peticion?.unsubscribe();
    this.abierto.set(false);
    this.filtro.set('');
    this.resultado.set(null);
    this.cargando.set(false);
    this.error.set('');
    this.aviso.set('');
    this.confirmacion.set(null);
    this.decidiendo.set(false);
    this.pagina = 0;
  }

  seleccionarFiltro(evento: Event): void {
    if (!this.abierto() || this.cargando() || this.decidiendo()) return;
    const valor = (evento.target as HTMLSelectElement | null)?.value;
    const opcion = this.estados.find(x => x.valor === valor);
    if (!opcion || opcion.valor === this.filtro()) return;
    this.filtro.set(opcion.valor);
    this.cargar(0);
  }

  actualizar(): void {
    if (this.abierto() && !this.cargando() && !this.decidiendo()) this.cargar(this.pagina);
  }

  cambiarPagina(pagina: number): void {
    const datos = this.resultado();
    if (!this.abierto() || this.cargando() || this.decidiendo() || !datos || !Number.isSafeInteger(pagina) ||
        pagina < 0 || pagina >= datos.totalPaginas || pagina === datos.pagina) return;
    this.cargar(pagina);
  }

  private cargar(pagina: number): void {
    if (!this.abierto() || !this.puedeConsultar() || this.auth.getUsuario()?.id !== this.organizadorId) {
      this.cerrar();
      return;
    }
    const id = this.partidoId, actor = this.organizadorId, estado = this.filtro();
    const generacion = ++this.generacion;
    this.peticion?.unsubscribe();
    this.pagina = pagina;
    this.confirmacion.set(null);
    this.resultado.set(null);
    this.error.set('');
    this.cargando.set(true);
    this.notificar('consultando');

    // El actor es determinado por el JWT en el servidor; nunca se envia usuarioId.
    this.peticion = this.servicio.listarParticipantes(id, {
      ...(estado ? { estado } : {}), pagina, tamanio: this.tamanio
    }).pipe(timeout({first:20_000})).subscribe({
      next: datos => {
        if (!this.vigente(id, actor, generacion)) return;
        if (!this.validar(datos, id, actor, pagina, estado)) {
          this.cargando.set(false);
          this.error.set('No pudimos interpretar el listado. Consultá nuevamente.');
          this.notificar('error');
          return;
        }
        const resumen: ResumenParticipantes = {partidoId:datos.partidoId,version:datos.version,estadoPartido:datos.estadoPartido,
          tipoInscripcion:datos.tipoInscripcion,cuposTotales:datos.cuposTotales,jugadoresAceptados:datos.jugadoresAceptados,
          solicitudesPendientes:datos.solicitudesPendientes,cuposDisponibles:datos.cuposDisponibles};
        this.versionMinima = datos.version;
        this.resumenVerificado = resumen;
        this.descartarDecisionAnterior(datos.version);
        // Si el total cambió y ya no existe esta página, volver al inicio una vez.
        if (pagina > 0 && pagina >= datos.totalPaginas) {
          this.cargar(0);
          return;
        }
        this.resultado.set(datos);
        this.cargando.set(false);
        // Al padre solo llegan estado, versión y contadores, nunca nombres o identidades.
        this.resumen.emit(resumen);
      },
      error: (error: unknown) => {
        if (!this.vigente(id, actor, generacion)) return;
        this.cargando.set(false);
        const status = (error as { status?: number } | null)?.status;
        if (error instanceof TimeoutError) {
          this.error.set('La consulta de participantes tardó demasiado. Intentá nuevamente.');
          this.notificar('error');
          return;
        }
        switch (status) {
          case 401: this.error.set('Tu sesión venció. Volvé a iniciar sesión.'); break;
          case 403: this.error.set('No tenés permiso para consultar estos participantes.'); break;
          case 404: this.error.set('El partido ya no está disponible.'); break;
          case 429: this.error.set('Demasiadas solicitudes. Esperá un momento antes de consultar.'); break;
          default: this.error.set('No pudimos cargar los participantes. Intentá nuevamente.');
        }
        this.notificar('error');
      }
    });
  }

  // El horario pertenece al partido en Argentina, no a la zona del navegador.
  // El servidor siempre vuelve a verificar fecha, permisos, estado y cupos.
  private ahora(): Date { return new Date(); }

  private antesDelInicio(): boolean {
    const c = this.condiciones;
    if (!c || c.id !== this.partidoId || c.organizadorId !== this.organizadorId ||
        c.vinculadoAReserva !== false || !/^\d{4}-\d{2}-\d{2}$/.test(c.fecha) ||
        !/^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?$/.test(c.horaInicio)) return false;
    const fecha = new Date(c.fecha + 'T00:00:00Z');
    if (!Number.isFinite(fecha.getTime()) || fecha.toISOString().slice(0,10) !== c.fecha) return false;
    const inicio = c.fecha + 'T' + (c.horaInicio.length === 5 ? c.horaInicio + ':00' : c.horaInicio.slice(0,8));
    const partes = new Intl.DateTimeFormat('en-CA', {
      timeZone:'America/Argentina/Buenos_Aires', year:'numeric', month:'2-digit', day:'2-digit',
      hour:'2-digit', minute:'2-digit', second:'2-digit', hourCycle:'h23'
    }).formatToParts(this.ahora());
    const valor = (tipo: string) => partes.find(x => x.type === tipo)?.value ?? '';
    const ahora = valor('year') + '-' + valor('month') + '-' + valor('day') + 'T' +
      valor('hour') + ':' + valor('minute') + ':' + valor('second');
    return inicio > ahora;
  }

  puedeDecidir(p: PartidoParticipanteListadoResponse, accion: Decision): boolean {
    const datos = this.resultado();
    if (!this.abierto() || this.cargando() || this.decidiendo() || this.administracionPendiente ||
        !this.puedeConsultar() || this.auth.getUsuario()?.id !== this.organizadorId ||
        !datos || datos.partidoId !== this.partidoId ||
        !this.antesDelInicio() || p.organizador ||
        p.usuarioId === this.organizadorId ||
        !datos.contenido.some(x => x === p)) return false;
    if (accion === 'expulsar') {
      // Solo aceptados. En ambos tipos de inscripción, antes del inicio,
      // con cupos consistentes. Un pendiente se rechaza, no se expulsa.
      return p.estado === 'ACEPTADO' && datos.jugadoresAceptados > 0 &&
        (datos.tipoInscripcion === 'DIRECTA' || datos.tipoInscripcion === 'APROBACION') &&
        (datos.estadoPartido === 'ABIERTO' ? datos.cuposDisponibles > 0 :
          datos.estadoPartido === 'COMPLETO' && datos.cuposDisponibles === 0);
    }
    if (datos.tipoInscripcion !== 'APROBACION' || p.estado !== 'PENDIENTE' ||
        datos.solicitudesPendientes <= 0) return false;
    if (accion === 'aceptar') return datos.estadoPartido === 'ABIERTO' && datos.cuposDisponibles > 0;
    return accion === 'rechazar' && (datos.estadoPartido === 'ABIERTO' || datos.estadoPartido === 'COMPLETO');
  }

  prepararDecision(participanteId: number, accion: Decision): void {
    if (this.confirmacion()) return;
    const datos = this.resultado();
    const p = datos?.contenido.find(x => x.participanteId === participanteId);
    if (!datos || !p || !this.puedeDecidir(p, accion)) return;
    this.confirmacion.set({ accion, participanteId, usuarioId:p.usuarioId, version:datos.version });
  }

  cancelarDecision(): void { if (!this.decidiendo()) this.confirmacion.set(null); }

  confirmarDecision(): void {
    const c = this.confirmacion(), datos = this.resultado();
    if (!c || this.decidiendo()) return;
    const p = datos?.contenido.find(x => x.participanteId === c.participanteId);
    this.confirmacion.set(null);
    if (!datos || !p || p.usuarioId !== c.usuarioId || datos.version !== c.version ||
        !this.puedeDecidir(p, c.accion)) return;

    const id = this.partidoId, actor = this.organizadorId, pagina = this.pagina;
    const generacion = ++this.generacion;
    this.peticion?.unsubscribe();
    this.decidiendo.set(true);
    this.resultado.set(null);
    this.aviso.set('');
    this.error.set('');
    this.notificar('decidiendo');
    const solicitud = c.accion === 'aceptar'
      ? this.servicio.aceptar(id, p.participanteId)
      : c.accion === 'rechazar' ? this.servicio.rechazar(id, p.participanteId)
      : this.servicio.expulsar(id, p.participanteId);
    this.peticion = solicitud.pipe(timeout({first:30_000})).subscribe({
      next: respuesta => {
        if (!this.vigente(id, actor, generacion)) return;
        this.decidiendo.set(false);
        if (!this.validarDecision(respuesta, id, p, c)) {
          this.error.set('No pudimos confirmar el resultado. Consultá el listado antes de intentar otra decisión.');
          this.notificar('error');
          return;
        }
        // Una escritura confirmada fija un piso de versión aunque después falle el GET.
        this.versionMinima = respuesta.version;
        this.decisionVerificada = {...respuesta};
        this.aviso.set(c.accion === 'aceptar' ? 'Solicitud aceptada.' :
          c.accion === 'rechazar' ? 'Solicitud rechazada.' : 'Jugador expulsado.');
        // Nunca inferir las filas, los cupos o la versión: releer del servidor.
        this.cargar(pagina);
      },
      error: (e: unknown) => {
        if (!this.vigente(id, actor, generacion)) return;
        this.decidiendo.set(false);
        const status = (e as { status?: number } | null)?.status;
        if (e instanceof TimeoutError) {
          this.error.set('La operación tardó demasiado. Puede haberse aplicado; consultá el listado antes de reintentar.');
          this.notificar('error');
          return;
        }
        switch (status) {
          case 401: this.error.set('Tu sesión venció. Volvé a iniciar sesión.'); break;
          case 403: this.error.set(c.accion === 'expulsar' ? 'No tenés permiso para expulsar al jugador.' : 'No tenés permiso para resolver esta solicitud.'); break;
          case 404: this.error.set('El partido o participante ya no está disponible. Consultá nuevamente.'); break;
          case 409: this.error.set('El estado o los cupos cambiaron. Consultá nuevamente antes de decidir.'); break;
          case 400: case 422: this.error.set('El servidor no pudo validar la decisión. Consultá nuevamente.'); break;
          case 429: this.error.set('Demasiadas solicitudes. Esperá un momento y consultá el listado.'); break;
          default: this.error.set('No pudimos confirmar el resultado. Consultá el listado antes de intentar otra decisión.');
        }
        this.notificar('error');
      }
    });
  }

  private validarDecision(r: PartidoParticipanteGestionResponse, id: number,
                          p: PartidoParticipanteListadoResponse, c: ConfirmacionDecision): boolean {
    return !!r && r.partidoId === id && r.participanteId === p.participanteId && r.usuarioId === p.usuarioId &&
      r.estado === (c.accion === 'aceptar' ? 'ACEPTADO' : c.accion === 'rechazar' ? 'RECHAZADO' : 'EXPULSADO') &&
      r.posicionPreferida === p.posicionPreferida &&
      (r.estadoPartido === 'ABIERTO' ? r.cuposDisponibles > 0 :
        c.accion !== 'expulsar' && r.estadoPartido === 'COMPLETO' && r.cuposDisponibles === 0) &&
      (c.accion !== 'aceptar' || r.jugadoresAceptados > 0) &&
      Number.isSafeInteger(r.version) && r.version > c.version &&
      Number.isSafeInteger(r.cuposTotales) && r.cuposTotales > 0 &&
      Number.isSafeInteger(r.jugadoresAceptados) && r.jugadoresAceptados >= 0 &&
      r.jugadoresAceptados <= r.cuposTotales &&
      Number.isSafeInteger(r.solicitudesPendientes) && r.solicitudesPendientes >= 0 &&
      r.cuposDisponibles === r.cuposTotales - r.jugadoresAceptados;
  }

  private vigente(id: number, actor: number, generacion: number): boolean {
    return this.abierto() && this.generacion === generacion && this.partidoId === id &&
      this.organizadorId === actor && this.actor() === actor && this.auth.getUsuario()?.id === actor;
  }

  private validar(datos: PartidoParticipantePaginaResponse, id: number, actor: number,
                  pagina: number, estado: EstadoParticipante | ''): boolean {
    if (!datos || datos.partidoId !== id || datos.pagina !== pagina || datos.tamanio !== this.tamanio ||
        !Number.isSafeInteger(datos.version) || datos.version < 0 || datos.version < this.versionMinima ||
        (this.versionAdministracion !== null && datos.version < this.versionAdministracion) ||
        !['ABIERTO','COMPLETO','EN_CURSO','FINALIZADO','CANCELADO'].includes(datos.estadoPartido) ||
        !['DIRECTA','APROBACION'].includes(datos.tipoInscripcion) ||
        !Number.isSafeInteger(datos.cuposTotales) || datos.cuposTotales < 1 ||
        !Number.isSafeInteger(datos.jugadoresAceptados) || datos.jugadoresAceptados < 0 ||
        datos.jugadoresAceptados > datos.cuposTotales ||
        !Number.isSafeInteger(datos.solicitudesPendientes) || datos.solicitudesPendientes < 0 ||
        datos.cuposDisponibles !== datos.cuposTotales - datos.jugadoresAceptados ||
        !Number.isSafeInteger(datos.totalElementos) || datos.totalElementos < 0 ||
        datos.totalPaginas !== Math.ceil(datos.totalElementos / this.tamanio) ||
        datos.primera !== (pagina === 0) || datos.ultima !== (pagina + 1 >= datos.totalPaginas) ||
        !Array.isArray(datos.contenido) ||
        datos.contenido.length !== Math.min(this.tamanio, Math.max(0, datos.totalElementos - pagina * this.tamanio))) return false;

    const participantes = new Set<number>();
    const usuarios = new Set<number>();
    for (const p of datos.contenido) {
      if (!this.validarParticipante(p, actor, estado) || participantes.has(p.participanteId) || usuarios.has(p.usuarioId)) return false;
      participantes.add(p.participanteId);
      usuarios.add(p.usuarioId);
    }
    return this.conocimientoCompatible(datos);
  }

  private conocimientoCompatible(datos: PartidoParticipantePaginaResponse): boolean {
    const resumen = this.resumenVerificado;
    if (resumen && resumen.version === datos.version &&
        (resumen.estadoPartido !== datos.estadoPartido || resumen.tipoInscripcion !== datos.tipoInscripcion ||
         resumen.cuposTotales !== datos.cuposTotales || resumen.jugadoresAceptados !== datos.jugadoresAceptados ||
         resumen.solicitudesPendientes !== datos.solicitudesPendientes || resumen.cuposDisponibles !== datos.cuposDisponibles)) return false;
    const decision = this.decisionVerificada;
    if (decision && decision.version === datos.version) {
      if (decision.estadoPartido !== datos.estadoPartido || decision.cuposTotales !== datos.cuposTotales ||
          decision.jugadoresAceptados !== datos.jugadoresAceptados || decision.solicitudesPendientes !== datos.solicitudesPendientes ||
          decision.cuposDisponibles !== datos.cuposDisponibles) return false;
      // Si la fila consta en esta página, debe coincidir con la decisión.
      // Puede quedar fuera por paginación, filtro o historial.
      const fila = datos.contenido.find(x => x.participanteId === decision.participanteId || x.usuarioId === decision.usuarioId);
      if (fila && (fila.participanteId !== decision.participanteId || fila.usuarioId !== decision.usuarioId ||
          fila.estado !== decision.estado || fila.posicionPreferida !== decision.posicionPreferida)) return false;
    }
    return true;
  }

  private validarParticipante(p: PartidoParticipanteListadoResponse, actor: number, estado: EstadoParticipante | ''): boolean {
    return !!p && Number.isSafeInteger(p.participanteId) && p.participanteId > 0 &&
      Number.isSafeInteger(p.usuarioId) && p.usuarioId > 0 &&
      typeof p.nombre === 'string' &&
      ['PENDIENTE','ACEPTADO','RECHAZADO','RETIRADO','EXPULSADO'].includes(p.estado) &&
      (!estado || p.estado === estado) && p.organizador === (p.usuarioId === actor) &&
      (p.posicionPreferida === null || ['ARQUERO','DEFENSOR','MEDIOCAMPISTA','DELANTERO','CUALQUIERA'].includes(p.posicionPreferida)) &&
      typeof p.createdAt === 'string' && Number.isFinite(Date.parse(p.createdAt)) &&
      typeof p.updatedAt === 'string' && Number.isFinite(Date.parse(p.updatedAt));
  }

  etiquetaParticipante(estado: EstadoParticipante): string {
    switch (estado) {
      case 'PENDIENTE': return 'Pendiente';
      case 'ACEPTADO': return 'Aceptado';
      case 'RECHAZADO': return 'Rechazado';
      case 'RETIRADO': return 'Retirado';
      case 'EXPULSADO': return 'Expulsado';
      default: return 'Estado no disponible';
    }
  }
  etiquetaPosicion(posicion: PosicionJugador | null): string {
    switch (posicion) {
      case 'ARQUERO': return 'Arquero';
      case 'DEFENSOR': return 'Defensor';
      case 'MEDIOCAMPISTA': return 'Mediocampista';
      case 'DELANTERO': return 'Delantero';
      case 'CUALQUIERA': return 'Cualquier posición';
      default: return 'Sin posición indicada';
    }
  }
  etiquetaPartido(estado: EstadoPartido): string {
    switch (estado) {
      case 'ABIERTO': return 'Abierto';
      case 'COMPLETO': return 'Completo';
      case 'EN_CURSO': return 'En curso';
      case 'FINALIZADO': return 'Finalizado';
      case 'CANCELADO': return 'Cancelado (historial)';
      default: return 'Estado no disponible';
    }
  }
}
