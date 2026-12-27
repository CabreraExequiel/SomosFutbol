CREATE TABLE partidos_abiertos (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organizador_id BIGINT NOT NULL,
    reserva_id BIGINT DEFAULT NULL,
    ciudad_id BIGINT NOT NULL,
    titulo VARCHAR(120) NOT NULL,
    descripcion VARCHAR(2000) DEFAULT NULL,
    modalidad VARCHAR(20) NOT NULL,
    fecha DATE NOT NULL,
    hora_inicio TIME NOT NULL,
    hora_fin TIME NOT NULL,
    ubicacion VARCHAR(255) NOT NULL,
    cupos_totales INT NOT NULL,
    precio_por_jugador DECIMAL(12,2) DEFAULT NULL,
    estado VARCHAR(20) NOT NULL DEFAULT 'ABIERTO',
    tipo_inscripcion VARCHAR(20) NOT NULL DEFAULT 'APROBACION',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    version BIGINT NOT NULL DEFAULT 0,

    PRIMARY KEY (id),

    UNIQUE KEY uk_partido_reserva (reserva_id),

    KEY idx_partido_organizador (organizador_id),
    KEY idx_partido_ciudad_estado_fecha
        (ciudad_id, estado, fecha, hora_inicio),
    KEY idx_partido_estado_fecha
        (estado, fecha, hora_inicio),
    KEY idx_partido_modalidad_fecha
        (modalidad, fecha),

    CONSTRAINT fk_partido_organizador
        FOREIGN KEY (organizador_id) REFERENCES users(id),

    CONSTRAINT fk_partido_reserva
        FOREIGN KEY (reserva_id) REFERENCES reservas(id),

    CONSTRAINT fk_partido_ciudad
        FOREIGN KEY (ciudad_id) REFERENCES ciudades(id),

    CONSTRAINT chk_partido_modalidad
        CHECK (modalidad IN (
            'FUTBOL_5', 'FUTBOL_7', 'FUTBOL_8',
            'FUTBOL_9', 'FUTBOL_11'
        )),

    CONSTRAINT chk_partido_estado
        CHECK (estado IN (
            'ABIERTO', 'COMPLETO', 'EN_CURSO',
            'FINALIZADO', 'CANCELADO'
        )),

    CONSTRAINT chk_partido_inscripcion
        CHECK (tipo_inscripcion IN ('DIRECTA', 'APROBACION')),

    CONSTRAINT chk_partido_cupos
        CHECK (cupos_totales BETWEEN 2 AND 22),

    CONSTRAINT chk_partido_precio
        CHECK (
            precio_por_jugador IS NULL
            OR precio_por_jugador >= 0
        ),

    CONSTRAINT chk_partido_horario
        CHECK (
            hora_inicio >= '00:00:00'
            AND hora_fin <= '23:59:59'
            AND hora_fin > hora_inicio
        )

) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_general_ci;