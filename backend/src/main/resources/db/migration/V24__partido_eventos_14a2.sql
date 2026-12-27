CREATE TABLE partido_eventos (
    id BIGINT NOT NULL AUTO_INCREMENT,
    partido_id BIGINT NOT NULL,
    actor_id BIGINT DEFAULT NULL,
    usuario_afectado_id BIGINT DEFAULT NULL,
    tipo_evento VARCHAR(40) NOT NULL,
    detalle VARCHAR(1000) DEFAULT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    KEY idx_evento_partido_fecha (partido_id, created_at, id),
    KEY idx_evento_actor (actor_id),
    KEY idx_evento_usuario_afectado (usuario_afectado_id),

    CONSTRAINT fk_evento_partido
        FOREIGN KEY (partido_id) REFERENCES partidos_abiertos(id),

    CONSTRAINT fk_evento_actor
        FOREIGN KEY (actor_id) REFERENCES users(id),

    CONSTRAINT fk_evento_usuario_afectado
        FOREIGN KEY (usuario_afectado_id) REFERENCES users(id),

    CONSTRAINT chk_evento_tipo
        CHECK (tipo_evento IN (
            'PARTIDO_CREADO',
            'PARTIDO_EDITADO',
            'PARTIDO_CANCELADO',
            'PARTIDO_COMPLETO',
            'PARTIDO_REABIERTO',
            'PARTIDO_INICIADO',
            'PARTIDO_FINALIZADO',
            'SOLICITUD_ENVIADA',
            'PARTICIPANTE_ACEPTADO',
            'PARTICIPANTE_RECHAZADO',
            'PARTICIPANTE_RETIRADO',
            'PARTICIPANTE_EXPULSADO'
        ))

) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_general_ci;