import {
  ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges,
  OnDestroy, OnInit, Output, inject, signal
} from '@angular/core';
import { Subscription, TimeoutError, timeout } from 'rxjs';

import { AuthService } from '../../services/auth.service';
import {
  MiInscripcionPartidoService, MiInscripcionPartidoResponse
} from '../../services/mi-inscripcion-partido.service';
import { PartidoParticipanteService } from '../../services/partido-participante.service';
import type { PartidoInscripcionResponse, PartidoParticipanteGestionResponse, PosicionJugador } from '../../models/partido-participante';

export type ResumenCuposPartido = Pick<MiInscripcionPartidoResponse,
  'partidoId' | 'estadoPartido' | 'tipoInscripcion' | 'cuposTotales' |
  'jugadoresAceptados' | 'cuposDisponibles'>;

// Solo una referencia de consistencia. Nunca se usa para deducir permisos.
type HuellaParticipacion = Pick<MiInscripcionPartidoResponse,
  'version' | 'participanteId' | 'estado' | 'posicionPreferida' |
  'estadoPartido' | 'jugadoresAceptados' | 'cuposDisponibles'> &
  Partial<Pick<MiInscripcionPartidoResponse,'tipoInscripcion' | 'organizador'>>;

@Component({
  selector: 'app-partido-inscripcion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="inscripcion" aria-label="Mi participación">
      <button type="button" class="secondary-button consultar-inscripcion"
        [disabled]="ocupado() !== null" (click)="consultar()">
        {{ estado() ? 'Actualizar mi inscripción' : 'Consultar participación' }}
      </button>

      @if (ocupado(); as fase) {
        <p class="inscripcion-info" role="status">
          {{ fase === 'envio' ? 'Enviando inscripción...' : fase === 'retiro' ? 'Procesando retiro...' : 'Consultando tu participación...' }}
        </p>
      }
      @if (mensaje()) {
        <p class="inscripcion-exito" role="status">{{ mensaje() }}</p>
      }
      @if (error()) {
        <p class="inscripcion-error" role="alert">{{ error() }}</p>
      }

      @if (estado(); as actual) {
        <p class="inscripcion-info">
          <strong>Tu participación:</strong> {{ etiquetaEstado(actual) }}
        </p>
        @if (confirmacionRetiro()) {
          <div class="retiro-confirmacion" role="group" aria-label="Confirmar retiro">
            <p class="inscripcion-info">{{ actual.estado === 'PENDIENTE' ? '¿Confirmás retirar tu solicitud de participación?' : '¿Confirmás retirarte del partido? Se liberará tu cupo.' }}</p>
            <button type="button" class="retiro-confirmar" (click)="confirmarRetiro()">Confirmar retiro</button>
            <button type="button" class="secondary-button retiro-cancelar" (click)="cancelarRetiro()">Volver</button>
          </div>
        } @else if (habilitadaRetiro(actual)) {
          <button type="button" class="retiro-iniciar" [disabled]="ocupado() !== null" (click)="prepararRetiro()">
            {{ actual.estado === 'PENDIENTE' ? 'Retirar solicitud' : 'Retirarme del partido' }}
          </button>
        }
        @if (habilitada(actual) && !confirmacionRetiro()) {
          <label class="inscripcion-posicion">
            <span>Posición preferida</span>
            <select (change)="seleccionarPosicion($event)"
              [disabled]="ocupado() !== null">
              @for (opcion of posiciones; track opcion.valor) {
                <option [value]="opcion.valor" [selected]="opcion.valor === posicion()">{{ opcion.etiqueta }}</option>
              }
            </select>
          </label>
          <button type="button" class="primary-button enviar-inscripcion"
            [disabled]="ocupado() !== null" (click)="inscribir()">
            {{ actual.tipoInscripcion === 'DIRECTA' ? 'Inscribirme' : 'Solicitar participación' }}
          </button>
        }
      }
    </section>
  `,
  styles: [`
    :host { display:block; min-width:0; }
    .inscripcion { display:grid; gap:10px; padding-top:14px; border-top:1px solid var(--borde, #e2e8f0); }
    .inscripcion button { width:100%; min-height:44px; white-space:normal; }
    .inscripcion-info, .inscripcion-error, .inscripcion-exito { margin:0; font-size:.85rem; overflow-wrap:anywhere; }
    .inscripcion-info { color:var(--texto, #334155); }
    .inscripcion-error { color:#991b1b; background:#fef2f2; padding:9px; border-radius:7px; }
    .inscripcion-exito { color:#166534; background:#f0fdf4; padding:9px; border-radius:7px; }
    .retiro-confirmacion { display:grid; gap:8px; padding:10px; border:1px solid #fecaca; border-radius:9px; }
    .retiro-iniciar,.retiro-confirmar { border:1px solid #fecaca; border-radius:8px; padding:10px; color:#991b1b; background:white; font:inherit; font-weight:650; cursor:pointer; }
    .retiro-confirmar { background:#991b1b; color:white; }
    .inscripcion-posicion { display:grid; gap:6px; font-size:.85rem; font-weight:600; }
    .inscripcion-posicion select { width:100%; min-height:44px; border:1px solid var(--borde, #e2e8f0); border-radius:8px; padding:8px; background:#fff; color:#0f172a; font:inherit; }
  `]
})
export class PartidoInscripcionComponent implements OnInit, OnChanges, OnDestroy {
  @Input({ required: true }) partidoId = 0;
  @Output() readonly resumen = new EventEmitter<ResumenCuposPartido>();
  @Output() readonly ocupacionIncierta = new EventEmitter<number>();

  private readonly auth = inject(AuthService);
  private readonly consulta = inject(MiInscripcionPartidoService);
  private readonly participantes = inject(PartidoParticipanteService);
  private sesion?: Subscription;
  private lectura?: Subscription;
  private escritura?: Subscription;
  private actor: number | null = null;
  private generacion = 0;
  private ultimaHuella: HuellaParticipacion | null = null;

  readonly estado = signal<MiInscripcionPartidoResponse | null>(null);
  readonly ocupado = signal<'consulta' | 'envio' | 'retiro' | null>(null);
  readonly confirmacionRetiro = signal<MiInscripcionPartidoResponse | null>(null);
  readonly error = signal('');
  readonly mensaje = signal('');
  readonly posicion = signal<PosicionJugador>('CUALQUIERA');
  readonly posiciones: ReadonlyArray<{ valor: PosicionJugador; etiqueta: string }> = [
    { valor: 'CUALQUIERA', etiqueta: 'Cualquiera' },
    { valor: 'ARQUERO', etiqueta: 'Arquero' },
    { valor: 'DEFENSOR', etiqueta: 'Defensor' },
    { valor: 'MEDIOCAMPISTA', etiqueta: 'Mediocampista' },
    { valor: 'DELANTERO', etiqueta: 'Delantero' }
  ];

  ngOnInit(): void {
    this.sesion = this.auth.usuario$.subscribe(usuario => {
      const nuevo = usuario?.id ?? null;
      if (this.actor !== nuevo) {
        this.actor = nuevo;
        this.limpiar();
      }
    });
  }

  ngOnChanges(): void {
    this.limpiar();
  }

  ngOnDestroy(): void {
    this.sesion?.unsubscribe();
    this.limpiar();
  }

  private limpiar(): void {
    this.generacion++;
    this.ultimaHuella = null;
    this.lectura?.unsubscribe();
    this.escritura?.unsubscribe();
    this.estado.set(null);
    this.ocupado.set(null);
    this.error.set('');
    this.mensaje.set('');
    this.posicion.set('CUALQUIERA');
    this.confirmacionRetiro.set(null);
  }

  consultar(): void {
    if (this.ocupado() !== null) return;
    this.confirmacionRetiro.set(null);
    this.mensaje.set('');
    const usuario = this.auth.getUsuario();
    if (!usuario || usuario.id !== this.actor) {
      this.estado.set(null);
      this.error.set('Volvé a iniciar sesión para consultar tu participación.');
      return;
    }
    if (!Number.isSafeInteger(this.partidoId) || this.partidoId <= 0) {
      this.estado.set(null);
      this.error.set('El partido no es válido.');
      return;
    }
    this.consultarServidor(this.partidoId, usuario.id, this.generacion);
  }

  private consultarServidor(id: number, actor: number, generacion: number): void {
    this.confirmacionRetiro.set(null);
    this.estado.set(null);
    this.error.set('');
    this.ocupado.set('consulta');
    this.ocupacionIncierta.emit(id);
    this.lectura?.unsubscribe();
    this.lectura = this.consulta.consultar(id).pipe(timeout({first:20_000})).subscribe({
      next: dato => {
        if (!this.vigente(id, actor, generacion)) return;
        this.ocupado.set(null);
        if (!this.validarConsulta(dato, id, actor)) {
          this.error.set('No pudimos verificar tu participación. Volvé a consultar.');
          return;
        }
        // La inscripción puede cambiar entre el POST y la consulta posterior.
        // Si el estado ya cambió, mostrar solo el resultado vigente.
        const anterior = this.ultimaHuella;
        if (anterior && dato.version > anterior.version &&
            (dato.estado !== anterior.estado || dato.participanteId !== anterior.participanteId ||
             !['ABIERTO', 'COMPLETO'].includes(dato.estadoPartido))) {
          this.mensaje.set('');
        }
        this.recordar(dato);
        this.estado.set(dato);
        this.posicion.set(dato.posicionPreferida ?? 'CUALQUIERA');
        // Solo se emiten datos de ocupación públicos, jamás usuarioId o participanteId.
        this.resumen.emit({
          partidoId: dato.partidoId, estadoPartido: dato.estadoPartido,
          tipoInscripcion: dato.tipoInscripcion, cuposTotales: dato.cuposTotales,
          jugadoresAceptados: dato.jugadoresAceptados, cuposDisponibles: dato.cuposDisponibles
        });
      },
      error: (e: unknown) => {
        if (!this.vigente(id, actor, generacion)) return;
        this.ocupado.set(null);
        this.error.set(this.textoError(e, false));
      }
    });
  }

  habilitada(dato: MiInscripcionPartidoResponse): boolean {
    return dato.puedeInscribirse === true && !dato.organizador &&
      dato.estadoPartido === 'ABIERTO' && dato.cuposDisponibles > 0 &&
      (dato.estado === null || dato.estado === 'RETIRADO') &&
      (dato.tipoInscripcion === 'DIRECTA' || dato.tipoInscripcion === 'APROBACION');
  }

  seleccionarPosicion(evento: Event): void {
    if (this.ocupado() !== null) return;
    const valor = (evento.target as HTMLSelectElement | null)?.value;
    const opcion = this.posiciones.find(p => p.valor === valor);
    if (opcion) this.posicion.set(opcion.valor);
  }

  inscribir(): void {
    const actual = this.estado();
    if (this.ocupado() !== null || this.confirmacionRetiro() || !actual || !this.habilitada(actual)) return;
    const usuario = this.auth.getUsuario();
    if (!usuario || usuario.id !== this.actor || actual.usuarioId !== usuario.id ||
        actual.partidoId !== this.partidoId) {
      this.estado.set(null);
      this.error.set('Volvé a iniciar sesión y consultá tu participación.');
      return;
    }
    const posicion = this.posicion();
    if (!this.posiciones.some(p => p.valor === posicion)) return;
    const id = this.partidoId;
    const actor = usuario.id;
    const generacion = ++this.generacion;
    this.lectura?.unsubscribe();
    this.escritura?.unsubscribe();

    // Nunca conservar permisos previos tras un intento de escritura.
    this.estado.set(null);
    this.mensaje.set('');
    this.error.set('');
    this.ocupado.set('envio');
    this.ocupacionIncierta.emit(id);
    this.escritura = this.participantes.inscribir(id, { posicionPreferida: posicion }).pipe(timeout({first:30_000})).subscribe({
      next: respuesta => {
        if (!this.vigente(id, actor, generacion)) return;
        if (this.validarInscripcion(respuesta, actual)) {
          this.recordar(respuesta);
          this.mensaje.set(respuesta.estado === 'ACEPTADO'
            ? 'Inscripción registrada.'
            : 'Solicitud enviada. Esperá la decisión del organizador.');
        } else {
          // Respuesta no verificable: no presentar un éxito ni elevar la versión.
          // Sí consultar de nuevo; esa consulta es de solo lectura.
          this.mensaje.set('');
        }
        // No deducir permisos ni cupos desde el POST. Releer el estado autoritativo.
        this.consultarServidor(id, actor, generacion);
      },
      error: (e: unknown) => {
        if (!this.vigente(id, actor, generacion)) return;
        this.ocupado.set(null);
        this.error.set(this.textoError(e, true));
        // No reintentar POST. La consulta explícita permite resolver un resultado incierto.
      }
    });
  }

  habilitadaRetiro(dato: MiInscripcionPartidoResponse): boolean {
    // El GET privado incorpora las reglas de reserva vinculada, horario y permisos.
    // El POST las revalida bajo bloqueo de fila: el cliente nunca decide el resultado.
    return this.ocupado() === null && this.estado() === dato &&
      this.actor !== null && this.auth.getUsuario()?.id === this.actor &&
      dato.usuarioId === this.actor && dato.partidoId === this.partidoId &&
      dato.puedeRetirarse === true && !dato.organizador &&
      (dato.tipoInscripcion === 'DIRECTA' || dato.tipoInscripcion === 'APROBACION') &&
      (dato.estadoPartido === 'ABIERTO' ? dato.cuposDisponibles > 0 :
        dato.estadoPartido === 'COMPLETO' && dato.cuposDisponibles === 0) &&
      (dato.estado === 'PENDIENTE' || (dato.estado === 'ACEPTADO' && dato.jugadoresAceptados > 0)) &&
      Number.isSafeInteger(dato.participanteId) && (dato.participanteId ?? 0) > 0;
  }

  prepararRetiro(): void {
    const dato = this.estado();
    if (dato && !this.confirmacionRetiro() && this.habilitadaRetiro(dato)) this.confirmacionRetiro.set(dato);
  }

  cancelarRetiro(): void { if (this.ocupado() === null) this.confirmacionRetiro.set(null); }

  confirmarRetiro(): void {
    const actual = this.estado(), confirmada = this.confirmacionRetiro();
    if (!confirmada || this.ocupado() !== null) return;
    this.confirmacionRetiro.set(null);
    if (!actual || actual !== confirmada || !this.habilitadaRetiro(actual)) return;
    const id = this.partidoId, actor = actual.usuarioId, generacion = ++this.generacion;
    this.lectura?.unsubscribe();
    this.escritura?.unsubscribe();
    this.estado.set(null);
    this.error.set('');
    this.mensaje.set('');
    this.ocupado.set('retiro');
    this.ocupacionIncierta.emit(id);
    // La identidad se obtiene del JWT; no se envia participanteId ni usuarioId.
    this.escritura = this.participantes.retirar(id).pipe(timeout({first:30_000})).subscribe({
      next: respuesta => {
        if (!this.vigente(id, actor, generacion)) return;
        if (!this.validarRetiro(respuesta, actual)) {
          this.ocupado.set(null);
          this.error.set('No pudimos confirmar el retiro. Consultá tu participación antes de volver a intentarlo.');
          return;
        }
        this.recordar(respuesta);
        this.mensaje.set(actual.estado === 'PENDIENTE' ? 'Solicitud retirada.' : 'Te retiraste del partido.');
        this.consultarServidor(id, actor, generacion);
      },
      error: (e: unknown) => {
        if (!this.vigente(id, actor, generacion)) return;
        this.ocupado.set(null);
        const status = (e as {status?: number} | null)?.status;
        this.error.set(e instanceof TimeoutError
          ? 'El retiro tardó demasiado. Puede haberse aplicado; consultá tu participación antes de reintentar.'
          : [400,401,403,404,409,422,429].includes(status ?? 0)
            ? this.textoError(e, true)
            : 'No pudimos confirmar el retiro. Consultá tu participación antes de volver a intentarlo.');
      }
    });
  }

  private validarInscripcion(r: PartidoInscripcionResponse, antes: MiInscripcionPartidoResponse): boolean {
    // El tipo de inscripción puede haber cambiado antes de adquirir el bloqueo en el servidor.
    // El GET posterior es el que confirma el estado actual, no el dato anterior.
    return !!r && r.partidoId === antes.partidoId &&
      Number.isSafeInteger(r.participanteId) && r.participanteId > 0 &&
      (antes.participanteId === null || r.participanteId === antes.participanteId) &&
      typeof r.reinscripcion === 'boolean' && (antes.estado !== 'RETIRADO' || r.reinscripcion) &&
      (r.estado === 'ACEPTADO' || r.estado === 'PENDIENTE') &&
      this.posiciones.some(p => p.valor === r.posicionPreferida) &&
      Number.isSafeInteger(r.version) && r.version > antes.version &&
      Number.isSafeInteger(r.jugadoresAceptados) && r.jugadoresAceptados >= 0 &&
      Number.isSafeInteger(r.cuposDisponibles) && r.cuposDisponibles >= 0 &&
      Number.isSafeInteger(r.jugadoresAceptados + r.cuposDisponibles) &&
      r.jugadoresAceptados + r.cuposDisponibles > 0 &&
      (r.estado !== 'ACEPTADO' || r.jugadoresAceptados > 0) &&
      (r.estadoPartido === 'ABIERTO' ? r.cuposDisponibles > 0 :
        r.estadoPartido === 'COMPLETO' && r.estado === 'ACEPTADO' && r.cuposDisponibles === 0);
  }

  private recordar(d: HuellaParticipacion): void {
    this.ultimaHuella = {version:d.version,participanteId:d.participanteId,estado:d.estado,
      posicionPreferida:d.posicionPreferida,estadoPartido:d.estadoPartido,
      jugadoresAceptados:d.jugadoresAceptados,cuposDisponibles:d.cuposDisponibles,
      tipoInscripcion:d.tipoInscripcion,organizador:d.organizador};
  }

  private huellaCompatible(d: HuellaParticipacion): boolean {
    const h = this.ultimaHuella;
    if (!h || d.version > h.version) return true;
    return d.version === h.version && d.participanteId === h.participanteId &&
      d.estado === h.estado && d.posicionPreferida === h.posicionPreferida &&
      d.estadoPartido === h.estadoPartido && d.jugadoresAceptados === h.jugadoresAceptados &&
      d.cuposDisponibles === h.cuposDisponibles &&
      (h.tipoInscripcion === undefined || d.tipoInscripcion === h.tipoInscripcion) &&
      (h.organizador === undefined || d.organizador === h.organizador);
  }

  private validarRetiro(r: PartidoParticipanteGestionResponse, antes: MiInscripcionPartidoResponse): boolean {
    return !!r && r.partidoId === antes.partidoId && r.usuarioId === antes.usuarioId &&
      r.participanteId === antes.participanteId && r.estado === 'RETIRADO' &&
      r.posicionPreferida === antes.posicionPreferida &&
      Number.isSafeInteger(r.version) && r.version > antes.version &&
      Number.isSafeInteger(r.cuposTotales) && r.cuposTotales > 0 &&
      Number.isSafeInteger(r.jugadoresAceptados) && r.jugadoresAceptados >= 0 &&
      r.jugadoresAceptados <= r.cuposTotales &&
      Number.isSafeInteger(r.solicitudesPendientes) && r.solicitudesPendientes >= 0 &&
      r.cuposDisponibles === r.cuposTotales - r.jugadoresAceptados &&
      (r.estadoPartido === 'ABIERTO' ? r.cuposDisponibles > 0 :
        antes.estado === 'PENDIENTE' && r.estadoPartido === 'COMPLETO' && r.cuposDisponibles === 0);
  }

  etiquetaEstado(dato: MiInscripcionPartidoResponse): string {
    if (dato.organizador) return 'Sos el organizador';
    switch (dato.estado) {
      case null: return dato.puedeInscribirse ? 'Sin inscripción' : 'Inscripción no disponible';
      case 'PENDIENTE': return 'Solicitud pendiente';
      case 'ACEPTADO': return 'Inscripción aceptada';
      case 'RECHAZADO': return 'Solicitud rechazada';
      case 'RETIRADO': return 'Te retiraste';
      case 'EXPULSADO': return 'Participación finalizada por el organizador';
      default: return 'Estado no disponible';
    }
  }

  private vigente(id: number, actor: number, generacion: number): boolean {
    return this.generacion === generacion && this.partidoId === id &&
      this.actor === actor && this.auth.getUsuario()?.id === actor;
  }

  private validarConsulta(dato: MiInscripcionPartidoResponse, id: number, actor: number): boolean {
    return !!dato && dato.partidoId === id && dato.usuarioId === actor &&
      typeof dato.organizador === 'boolean' && typeof dato.puedeInscribirse === 'boolean' &&
      typeof dato.puedeRetirarse === 'boolean' &&
      (dato.estado === null || ['PENDIENTE','ACEPTADO','RECHAZADO','RETIRADO','EXPULSADO'].includes(dato.estado)) &&
      (dato.estado === null
        ? dato.participanteId === null
        : Number.isSafeInteger(dato.participanteId) && (dato.participanteId ?? 0) > 0) &&
      (dato.posicionPreferida === null || this.posiciones.some(p => p.valor === dato.posicionPreferida)) &&
      ['ABIERTO','COMPLETO','EN_CURSO','FINALIZADO','CANCELADO'].includes(dato.estadoPartido) &&
      ['DIRECTA','APROBACION'].includes(dato.tipoInscripcion) &&
      Number.isSafeInteger(dato.version) && dato.version >= 0 &&
      Number.isSafeInteger(dato.cuposTotales) && dato.cuposTotales > 0 &&
      Number.isSafeInteger(dato.jugadoresAceptados) && dato.jugadoresAceptados >= 0 &&
      dato.jugadoresAceptados <= dato.cuposTotales &&
      dato.cuposDisponibles === dato.cuposTotales - dato.jugadoresAceptados && this.huellaCompatible(dato);
  }

  private textoError(error: unknown, escritura: boolean): string {
    if (error instanceof TimeoutError) return escritura
      ? 'La inscripción tardó demasiado. Puede haberse aplicado; consultá tu participación antes de reintentar.'
      : 'La consulta tardó demasiado. Intentá nuevamente.';
    const estado = (error as { status?: number } | null)?.status;
    switch (estado) {
      case 401: return 'Tu sesión venció. Volvé a iniciar sesión.';
      case 403: return 'No tenés permiso para realizar esta operación.';
      case 404: return 'El partido ya no está disponible.';
      case 409: return 'El partido o tu inscripción cambió. Consultá nuevamente antes de actuar.';
      case 400: case 422: return 'El servidor no pudo validar la solicitud. Consultá nuevamente antes de actuar.';
      case 429: return 'Demasiadas solicitudes. Esperá un momento y consultá nuevamente.';
      default: return escritura
        ? 'No pudimos confirmar el resultado. Consultá tu participación antes de volver a inscribirte.'
        : 'No pudimos consultar tu participación. Intentá nuevamente.';
    }
  }
}
