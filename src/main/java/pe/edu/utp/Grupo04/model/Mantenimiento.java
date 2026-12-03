
package pe.edu.utp.Grupo04.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import pe.edu.utp.Grupo04.model.enums.EstadoMantenimiento;

import java.time.LocalDate;

@Entity
@Table(name = "mantenimientos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Mantenimiento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "equipo_id")
    private Equipo equipo;

    private LocalDate fechaMantenimiento;

    private String tipo;

    private String descripcion;

    private String observaciones;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", length = 20)
    private EstadoMantenimiento estado = EstadoMantenimiento.PROGRAMADO;

    @Column(name = "fecha_cierre")
    private LocalDate fechaCierre;

    @PrePersist
    public void inicializarEstado() {
        if (estado == null) {
            estado = EstadoMantenimiento.PROGRAMADO;
        }
    }
}
