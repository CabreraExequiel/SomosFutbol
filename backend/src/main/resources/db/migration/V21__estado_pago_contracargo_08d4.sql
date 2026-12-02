-- Somos Futbol - Etapa 08D4
-- Conserva los estados originales y agrega CONTRACARGO.

ALTER TABLE pagos
    MODIFY COLUMN estado
    ENUM(
        'APROBADO',
        'PENDIENTE',
        'RECHAZADO',
        'REEMBOLSADO',
        'CONTRACARGO'
    )
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci
    NOT NULL;
