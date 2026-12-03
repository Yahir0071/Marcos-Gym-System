package pe.edu.utp.Grupo04.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.Equipo;
import pe.edu.utp.Grupo04.model.Mantenimiento;
import pe.edu.utp.Grupo04.model.enums.EstadoEquipo;
import pe.edu.utp.Grupo04.model.enums.EstadoMantenimiento;
import pe.edu.utp.Grupo04.repository.EquipoRepository;
import pe.edu.utp.Grupo04.repository.MantenimientoRepository;
import pe.edu.utp.Grupo04.service.MantenimientoService;
import pe.edu.utp.Grupo04.service.TarifaInscripcion;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional
public class MantenimientoServiceImpl implements MantenimientoService {

    private final MantenimientoRepository mantenimientoRepository;
    private final EquipoRepository equipoRepository;

    public MantenimientoServiceImpl(
            MantenimientoRepository mantenimientoRepository,
            EquipoRepository equipoRepository) {
        this.mantenimientoRepository = mantenimientoRepository;
        this.equipoRepository = equipoRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Mantenimiento> listarTodos() {
        return mantenimientoRepository.findAllByOrderByFechaMantenimientoDescIdDesc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Mantenimiento> listarPorEquipoId(Long equipoId) {
        return mantenimientoRepository.findByEquipoId(equipoId);
    }

    @Override
    public Mantenimiento registrarMantenimiento(Long equipoId, Mantenimiento mantenimiento) {

        Equipo equipo = buscarEquipo(equipoId);

        if (mantenimiento.getFechaMantenimiento() == null) {
            mantenimiento.setFechaMantenimiento(LocalDate.now(TarifaInscripcion.ZONA_LIMA));
        }

        if (mantenimiento.getEstado() == null) {
            mantenimiento.setEstado(EstadoMantenimiento.PROGRAMADO);
        }

        mantenimiento.setFechaCierre(null);
        mantenimiento.setEquipo(equipo);

        if ("Correctivo".equalsIgnoreCase(mantenimiento.getTipo())) {
            equipo.setEstado(EstadoEquipo.EN_MANTENIMIENTO);
            equipoRepository.save(equipo);
        }

        return mantenimientoRepository.save(mantenimiento);
    }

    @Override
    public Mantenimiento actualizarMantenimiento(
            Long id, Long equipoId, Mantenimiento datos) {

        Mantenimiento existente = buscarMantenimiento(id);
        if (existente.getEstado() == EstadoMantenimiento.COMPLETADO) {
            throw new IllegalStateException("No se puede editar un mantenimiento que ya fue completado.");
        }

        Equipo equipoAnterior = existente.getEquipo();
        boolean eraCorrectivo = "Correctivo".equalsIgnoreCase(existente.getTipo());
        Equipo equipo = buscarEquipo(equipoId);

        existente.setEquipo(equipo);
        existente.setFechaMantenimiento(datos.getFechaMantenimiento());
        existente.setTipo(datos.getTipo());
        existente.setDescripcion(datos.getDescripcion());
        existente.setObservaciones(datos.getObservaciones());

        // Mantener el estado y fecha de cierre existentes.
        if (existente.getEstado() == null) {
            existente.setEstado(EstadoMantenimiento.PROGRAMADO);
        }

        boolean esCorrectivoAhora = "Correctivo".equalsIgnoreCase(existente.getTipo());
        if (eraCorrectivo && equipoAnterior != null
                && (!equipoAnterior.getId().equals(equipo.getId()) || !esCorrectivoAhora)
                && equipoAnterior.getEstado() == EstadoEquipo.EN_MANTENIMIENTO
                && !tieneOtrosCorrectivosAbiertos(equipoAnterior.getId(), existente.getId())) {
            equipoAnterior.setEstado(EstadoEquipo.OPERATIVO);
            equipoRepository.save(equipoAnterior);
        }

        if (esCorrectivoAhora) {
            equipo.setEstado(EstadoEquipo.EN_MANTENIMIENTO);
            equipoRepository.save(equipo);
        }

        return mantenimientoRepository.save(existente);
    }

    @Override
    public void eliminarMantenimiento(Long id) {

        Mantenimiento mantenimiento = buscarMantenimiento(id);

        if (mantenimiento.getEquipo() != null
                && "Correctivo".equalsIgnoreCase(mantenimiento.getTipo())
                && mantenimiento.getEstado() != EstadoMantenimiento.COMPLETADO) {

            Equipo equipo = mantenimiento.getEquipo();
            if (equipo.getEstado() == EstadoEquipo.EN_MANTENIMIENTO
                    && !tieneOtrosCorrectivosAbiertos(equipo.getId(), mantenimiento.getId())) {
                equipo.setEstado(EstadoEquipo.OPERATIVO);
                equipoRepository.save(equipo);
            }
        }

        mantenimientoRepository.delete(mantenimiento);
    }

    @Override
    public Mantenimiento finalizarMantenimiento(Long id) {

        Mantenimiento mantenimiento = buscarMantenimiento(id);

        if (mantenimiento.getEstado() == EstadoMantenimiento.COMPLETADO) {
            throw new IllegalStateException("Este mantenimiento ya fue finalizado.");
        }

        mantenimiento.setEstado(EstadoMantenimiento.COMPLETADO);
        mantenimiento.setFechaCierre(LocalDate.now(TarifaInscripcion.ZONA_LIMA));

        Equipo equipo = mantenimiento.getEquipo();
        if (equipo != null
                && "Correctivo".equalsIgnoreCase(mantenimiento.getTipo())
                && equipo.getEstado() == EstadoEquipo.EN_MANTENIMIENTO
                && !tieneOtrosCorrectivosAbiertos(equipo.getId(), mantenimiento.getId())) {
            equipo.setEstado(EstadoEquipo.OPERATIVO);
            equipoRepository.save(equipo);
        }

        return mantenimientoRepository.save(mantenimiento);
    }

    private boolean tieneOtrosCorrectivosAbiertos(Long equipoId, Long mantenimientoIdExcluido) {
        return mantenimientoRepository.existsByEquipoIdAndIdNotAndTipoIgnoreCaseAndEstadoNot(
                equipoId, mantenimientoIdExcluido, "Correctivo", EstadoMantenimiento.COMPLETADO);
    }

    private Equipo buscarEquipo(Long equipoId) {
        return equipoRepository.findById(equipoId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Equipo no encontrado con ID: " + equipoId));
    }

    private Mantenimiento buscarMantenimiento(Long id) {
        return mantenimientoRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Mantenimiento no encontrado con ID: " + id));
    }
}
