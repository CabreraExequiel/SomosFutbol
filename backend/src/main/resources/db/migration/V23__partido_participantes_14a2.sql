CREATE TABLE partido_participantes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    partido_id BIGINT NOT NULL,
    usuario_id BIGINT NOT NULL,
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    posicion_preferida VARCHAR(20) DEFAULT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    UNIQUE KEY uk_partido_usuario (partido_id, usuario_id),

    KEY idx_participante_partido_estado (partido_id, estado),
    KEY idx_participante_usuario_estado (usuario_id, estado),

    CONSTRAINT fk_participante_partido
        FOREIGN KEY (partido_id) REFERENCES partidos_abiertos(id),

    CONSTRAINT fk_participante_usuario
        FOREIGN KEY (usuario_id) REFERENCES users(id),

    CONSTRAINT chk_participante_estado
        CHECK (estado IN (
            'PENDIENTE', 'ACEPTADO', 'RECHAZADO',
            'RETIRADO', 'EXPULSADO'
        )),

    CONSTRAINT chk_participante_posicion
        CHECK (
            posicion_preferida IS NULL
            OR posicion_preferida IN (
                'ARQUERO', 'DEFENSOR', 'MEDIOCAMPISTA',
                'DELANTERO', 'CUALQUIERA'
            )
        )

) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_general_ci;