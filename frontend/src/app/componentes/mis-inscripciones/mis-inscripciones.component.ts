import { ChangeDetectionStrategy, Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription, TimeoutError } from 'rxjs';
import { AuthService } from '../../services/auth.service';
import { estadosInscripcion, MisInscripcionesService } from '../../services/mis-inscripciones.service';
import type { MisInscripcionesPagina, VistaInscripciones } from '../../models/mis-inscripciones';
import type { EstadoParticipante, PosicionJugador } from '../../models/partido-participante';

@Component({
  selector: 'app-mis-inscripciones',
  imports: [RouterLink],
  templateUrl: './mis-inscripciones.component.html',
  styleUrl: './mis-inscripciones.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class MisInscripcionesComponent implements OnInit, OnDestroy {
  private readonly auth = inject(AuthService);
  private readonly api = inject(MisInscripcionesService);
  private sesion?: Subscription;
  private consulta?: Subscription;
  private actor: number | null = null;
  private turno = 0;
  private pagina = 0;

  readonly vista = signal<VistaInscripciones>('ACTIVAS');
  readonly estado = signal<EstadoParticipante | ''>('');
  readonly resultado = signal<MisInscripcionesPagina | null>(null);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly conSesion = signal(false);
  readonly vistas = [
    { id: 'ACTIVAS', nombre: 'Activas' },
    { id: 'HISTORIAL', nombre: 'Historial' },
    { id: 'TODAS', nombre: 'Todas' }
  ] as const;
  readonly estados = estadosInscripcion;
  readonly opciones = Object.keys(estadosInscripcion) as EstadoParticipante[];
  readonly partidos = { ABIERTO: 'Abierto', COMPLETO: 'Completo', EN_CURSO: 'En juego',
    CANCELADO: 'Cancelado', FINALIZADO: 'Finalizado' };
  readonly posiciones: Record<PosicionJugador, string> = { ARQUERO: 'Arquero', DEFENSOR: 'Defensor',
    MEDIOCAMPISTA: 'Mediocampista', DELANTERO: 'Delantero', CUALQUIERA: 'Cualquier posición' };
  readonly pesos = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS', minimumFractionDigits: 0 });
  readonly calendario = new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });

  ngOnInit(): void {
    this.sesion = this.auth.usuario$.subscribe(usuario => {
      this.invalidar();
      this.actor = usuario?.id ?? null;
      this.vista.set('ACTIVAS');
      this.estado.set('');
      this.conSesion.set(this.actor !== null);
      if (this.actor !== null) this.cargar(0);
    });
  }

  ngOnDestroy(): void {
    this.sesion?.unsubscribe();
    this.invalidar();
  }

  private invalidar(): void {
    ++this.turno;
    this.consulta?.unsubscribe();
    this.resultado.set(null);
    this.cargando.set(false);
    this.error.set('');
  }

  private vigente(turno: number): boolean {
    if (turno !== this.turno) return false;
    const usuario = this.auth.getUsuario();
    if (turno !== this.turno) return false;
    if (this.actor === null || usuario?.id !== this.actor) {
      this.invalidar();
      this.conSesion.set(false);
      return false;
    }
    return true;
  }

  elegir(vista: VistaInscripciones): void {
    if (this.vista() === vista) return;
    this.vista.set(vista);
    this.estado.set('');
    this.cargar(0);
  }

  filtrar(valor: string): void {
    if (valor && !Object.hasOwn(this.estados, valor)) return;
    this.estado.set(valor as EstadoParticipante | '');
    this.cargar(0);
  }

  actualizar(): void {
    if (!this.cargando()) this.cargar(this.pagina);
  }

  mover(paso: -1 | 1): void {
    const p = this.resultado();
    if (!p || p.pagina + paso < 0 || p.pagina + paso >= p.totalPaginas || p.pagina + paso > 10000) return;
    this.cargar(p.pagina + paso);
  }

  fecha(valor: string): string {
    const fecha = new Date(valor + 'T00:00:00Z');
    return Number.isFinite(fecha.getTime()) ? this.calendario.format(fecha) : 'Fecha por confirmar';
  }

  private cargar(pagina: number): void {
    this.invalidar();
    const turno = this.turno;
    if (!this.vigente(turno)) return;
    this.pagina = pagina;
    this.cargando.set(true);
    this.consulta = this.api.listar(this.vista(), this.estado(), pagina).subscribe({
      next: datos => {
        if (!this.vigente(turno)) return;
        if (pagina > 0 && !datos.contenido.length) {
          this.cargar(0);
          return;
        }
        this.cargando.set(false);
        this.resultado.set(datos);
      },
      error: err => {
        if (!this.vigente(turno)) return;
        this.cargando.set(false);
        this.error.set(err instanceof TimeoutError ? 'La consulta tardó demasiado.' :
          err?.status === 401 ? 'Volvé a iniciar sesión.' :
          err?.status === 403 ? 'Tu cuenta no tiene acceso a estas inscripciones.' :
          'No pudimos cargar tus inscripciones. Probá de nuevo.');
      }
    });
  }
}
