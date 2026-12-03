package pe.edu.utp.Grupo04.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pe.edu.utp.Grupo04.model.Mantenimiento;
import pe.edu.utp.Grupo04.model.enums.EstadoMantenimiento;

import java.util.List;

@Repository
public interface MantenimientoRepository extends JpaRepository<Mantenimiento, Long> {
    List<Mantenimiento> findAllByOrderByFechaMantenimientoDescIdDesc();
    List<Mantenimiento> findByEquipoId(Long equipoId);
    boolean existsByEquipoIdAndIdNotAndTipoIgnoreCaseAndEstadoNot(
            Long equipoId, Long idExcluido, String tipo, EstadoMantenimiento estadoExcluido);
}