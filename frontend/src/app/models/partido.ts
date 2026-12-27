export type ModalidadPartido =
  | 'FUTBOL_5'
  | 'FUTBOL_7'
  | 'FUTBOL_8'
  | 'FUTBOL_9'
  | 'FUTBOL_11';

export type EstadoPartido =
  | 'ABIERTO'
  | 'COMPLETO'
  | 'EN_CURSO'
  | 'FINALIZADO'
  | 'CANCELADO';

export type TipoInscripcionPartido =
  | 'DIRECTA'
  | 'APROBACION';

export interface PartidoListado {
  id: number;
  titulo: string;
  descripcion: string | null;

  modalidad: ModalidadPartido;
  estado: EstadoPartido;
  tipoInscripcion: TipoInscripcionPartido;

  fecha: string;
  horaInicio: string;
  horaFin: string;

  ciudadId: number;
  ciudad: string;
  provincia: string;
  ubicacion: string;

  organizadorId: number;
  organizadorNombre: string;

  cuposTotales: number;
  jugadoresAceptados: number;
  cuposDisponibles: number;

  precioPorJugador: number | null;

  vinculadoAReserva: boolean;
}

export interface PartidoPagina {
  contenido: PartidoListado[];

  pagina: number;
  tamanio: number;

  totalElementos: number;
  totalPaginas: number;

  primera: boolean;
  ultima: boolean;
}

export interface PartidoFiltros {
  ciudadId?: number;
  modalidad?: ModalidadPartido;
  fechaDesde?: string;
  pagina: number;
  tamanio: number;
}
