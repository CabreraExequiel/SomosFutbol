-- Somos Futbol - Etapa 11C
-- Tabla de promociones de canchas.

CREATE TABLE IF NOT EXISTS promociones_cancha (
    id BIGINT NOT NULL AUTO_INCREMENT,
    cancha_id BIGINT NOT NULL,
    titulo VARCHAR(80) NOT NULL,
    descuento_pct INT NOT NULL,
    fecha_desde DATE NOT NULL,
    fecha_hasta DATE NOT NULL,
    hora_inicio TIME NOT NULL,
    hora_fin TIME NOT NULL,
    activa BIT(1) NOT NULL DEFAULT b'1',
    PRIMARY KEY (id),
    KEY idx_promo_cancha_vigencia (
        cancha_id,
        activa,
        fecha_desde,
        fecha_hasta
    ),
    CONSTRAINT fk_promo_cancha_cancha
        FOREIGN KEY (cancha_id)
        REFERENCES canchas (id)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_general_ci;
