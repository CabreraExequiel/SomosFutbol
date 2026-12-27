package com.canchasya.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "partidos_abiertos",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_partido_reserva",
            columnNames = "reserva_id"
        )
    }
)
@Getter
@Setter
public class PartidoAbierto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "organizador_id",
        nullable = false,
        foreignKey = @ForeignKey(name = "fk_partido_organizador")
    )
    private User organizador;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "reserva_id",
        foreignKey = @ForeignKey(name = "fk_partido_reserva")
    )
    private Reserva reserva;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "ciudad_id",
        nullable = false,
        foreignKey = @ForeignKey(name = "fk_partido_ciudad")
    )
    private Ciudad ciudad;

    @Column(nullable = false, length = 120)
    private String titulo;

    @Column(length = 2000)
    private String descripcion;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ModalidadPartido modalidad;

    @Column(nullable = false)
    private LocalDate fecha;

    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    @Column(name = "hora_fin", nullable = false)
    private LocalTime horaFin;

    @Column(nullable = false, length = 255)
    private String ubicacion;

    @Column(name = "cupos_totales", nullable = false)
    private Integer cuposTotales;

    @Column(
        name = "precio_por_jugador",
        precision = 12,
        scale = 2
    )
    private BigDecimal precioPorJugador;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private EstadoPartido estado = EstadoPartido.ABIERTO;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(
        name = "tipo_inscripcion",
        nullable = false,
        length = 20
    )
    private TipoInscripcionPartido tipoInscripcion =
        TipoInscripcionPartido.APROBACION;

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

    @Version
    @Column(nullable = false)
    private Long version;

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
