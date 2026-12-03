package pe.edu.utp.Grupo04.model;

import static pe.edu.utp.Grupo04.service.TarifaInscripcion.ZONA_LIMA;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;


@Entity
@Table(name = "pagos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Pago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "membresia_id")
    private Membresia membresia;

    @Column(nullable = false)
    private Double monto;

    private LocalDateTime fechaPago = LocalDateTime.now(ZONA_LIMA);

    private String metodoPago;

    @Column(length = 80, unique = true)
    private String referencia;
}
