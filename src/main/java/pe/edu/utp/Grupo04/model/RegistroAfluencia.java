package pe.edu.utp.Grupo04.model;

import static pe.edu.utp.Grupo04.service.TarifaInscripcion.ZONA_LIMA;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import pe.edu.utp.Grupo04.model.enums.FranjaHoraria;

import java.time.LocalDate;
import java.time.LocalDateTime;


@Entity
@Table(name = "registros_afluencia", uniqueConstraints = @UniqueConstraint(
        name = "uq_afluencia_fecha_franja", columnNames = {"fecha", "franja_horaria"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RegistroAfluencia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private LocalDate fecha;

    @Enumerated(EnumType.STRING)
    private FranjaHoraria franjaHoraria;

    private Integer concurrenciaAprox; // Cantidad de personas ingresada por el admin

    private LocalDateTime fechaRegistro = LocalDateTime.now(ZONA_LIMA);
}
