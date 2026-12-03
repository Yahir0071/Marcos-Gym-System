package pe.edu.utp.Grupo04.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pe.edu.utp.Grupo04.model.Reclamacion;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReclamacionRepository extends JpaRepository<Reclamacion, Long> {
    List<Reclamacion> findAllByOrderByFechaRegistroDesc();
    Optional<Reclamacion> findByCodigo(String codigo);
}
