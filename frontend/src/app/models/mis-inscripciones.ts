import type { EstadoPartido, ModalidadPartido, TipoInscripcionPartido } from './partido';
import type { EstadoParticipante, PosicionJugador } from './partido-participante';

export type VistaInscripciones = 'ACTIVAS' | 'HISTORIAL' | 'TODAS';
export interface InscripcionPropia {
  partidoId: number;
  titulo: string;
  modalidad: ModalidadPartido;
  fecha: string;
  horaInicio: string;
  horaFin: string;
  ciudad: string;
  provincia?: string | null;
  ubicacion?: string | null;
  precioPorJugador?: number | null;
  estadoPartido: EstadoPartido;
  tipoInscripcion: TipoInscripcionPartido;
  estado: EstadoParticipante;
  posicionPreferida?: PosicionJugador | null;
  cuposTotales: number;
  jugadoresAceptados: number;
  cuposDisponibles: number;
  activa: boolean;
  version: number;
}

export interface MisInscripcionesPagina {
  contenido: InscripcionPropia[];
  totalElementos: number;
  totalPaginas: number;
  pagina: number;
  tamanio: number;
  primera: boolean;
  ultima: boolean;
}
