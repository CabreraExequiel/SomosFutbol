import type { EstadoPartido, TipoInscripcionPartido } from './partido';

export type EstadoParticipante =
  | 'PENDIENTE' | 'ACEPTADO' | 'RECHAZADO' | 'RETIRADO' | 'EXPULSADO';

export type PosicionJugador =
  | 'ARQUERO' | 'DEFENSOR' | 'MEDIOCAMPISTA' | 'DELANTERO' | 'CUALQUIERA';

export interface PartidoInscripcionRequest {
  posicionPreferida: PosicionJugador;
}

export interface PartidoInscripcionResponse {
  participanteId: number;
  partidoId: number;
  estado: EstadoParticipante;
  posicionPreferida: PosicionJugador;
  estadoPartido: EstadoPartido;
  jugadoresAceptados: number;
  cuposDisponibles: number;
  version: number;
  reinscripcion: boolean;
}

export interface PartidoParticipanteGestionResponse {
  partidoId: number;
  participanteId: number;
  usuarioId: number;
  estado: EstadoParticipante;
  posicionPreferida: PosicionJugador | null;
  estadoPartido: EstadoPartido;
  cuposTotales: number;
  jugadoresAceptados: number;
  solicitudesPendientes: number;
  cuposDisponibles: number;
  version: number;
}

export interface PartidoParticipanteListadoResponse {
  participanteId: number;
  usuarioId: number;
  nombre: string;
  estado: EstadoParticipante;
  posicionPreferida: PosicionJugador | null;
  organizador: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface PartidoParticipantePaginaResponse {
  partidoId: number;
  version: number;
  estadoPartido: EstadoPartido;
  tipoInscripcion: TipoInscripcionPartido;
  cuposTotales: number;
  jugadoresAceptados: number;
  solicitudesPendientes: number;
  cuposDisponibles: number;
  contenido: PartidoParticipanteListadoResponse[];
  pagina: number;
  tamanio: number;
  totalElementos: number;
  totalPaginas: number;
  primera: boolean;
  ultima: boolean;
}

export interface PartidoParticipanteFiltros {
  estado?: EstadoParticipante;
  pagina?: number;
  tamanio?: number;
}
