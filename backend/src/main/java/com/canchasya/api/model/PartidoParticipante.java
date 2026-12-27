package com.canchasya.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "partido_participantes",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_partido_usuario",
            columnNames = {"partido_id", "usuario_id"}
        )
    }
)
@Getter
@Setter
public class PartidoParticipante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "partido_id",
        nullable = false,
        foreignKey = @ForeignKey(name = "fk_participante_partido")
    )
    private PartidoAbierto partido;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "usuario_id",
        nullable = false,
        foreignKey = @ForeignKey(name = "fk_participante_usuario")
    )
    private User usuario;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private EstadoParticipante estado =
        EstadoParticipante.PENDIENTE;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "posicion_preferida", length = 20)
    private PosicionJugador posicionPreferida;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void prePersist() {

        LocalDateTime ahora =
            LocalDateTime.now(ZoneOffset.UTC);

        createdAt = ahora;
        updatedAt = ahora;
    }

    @PreUpdate
    protected void preUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
