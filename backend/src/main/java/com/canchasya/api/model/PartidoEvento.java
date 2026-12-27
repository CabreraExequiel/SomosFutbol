package com.canchasya.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "partido_eventos")
@Getter
@Setter
public class PartidoEvento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "partido_id",
        nullable = false,
        updatable = false,
        foreignKey = @ForeignKey(name = "fk_evento_partido")
    )
    private PartidoAbierto partido;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "actor_id",
        updatable = false,
        foreignKey = @ForeignKey(name = "fk_evento_actor")
    )
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "usuario_afectado_id",
        updatable = false,
        foreignKey = @ForeignKey(
            name = "fk_evento_usuario_afectado"
        )
    )
    private User usuarioAfectado;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(
        name = "tipo_evento",
        nullable = false,
        length = 40,
        updatable = false
    )
    private TipoEventoPartido tipoEvento;

    @Column(length = 1000, updatable = false)
    private String detalle;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime createdAt;

    @PrePersist
    protected void prePersist() {
        createdAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
