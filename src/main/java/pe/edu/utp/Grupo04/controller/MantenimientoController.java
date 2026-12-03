
package pe.edu.utp.Grupo04.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import pe.edu.utp.Grupo04.dto.MantenimientoDTO;
import pe.edu.utp.Grupo04.model.Mantenimiento;
import pe.edu.utp.Grupo04.model.enums.EstadoEquipo;
import pe.edu.utp.Grupo04.model.enums.EstadoMantenimiento;
import pe.edu.utp.Grupo04.service.EquipoService;
import pe.edu.utp.Grupo04.service.MantenimientoService;

import java.util.stream.Collectors;

@Controller
public class MantenimientoController {

    private final MantenimientoService mantenimientoService;
    private final EquipoService equipoService;

    public MantenimientoController(
            MantenimientoService mantenimientoService,
            EquipoService equipoService) {
        this.mantenimientoService = mantenimientoService;
        this.equipoService = equipoService;
    }

    // LISTAR MANTENIMIENTOS
    @GetMapping("/admin/mantenimientos")
    public String mantenimientosAdmin(Model model) {
        var abiertas = mantenimientoService.listarTodos().stream()
                .filter(m -> m.getEstado() != EstadoMantenimiento.COMPLETADO)
                .toList();
        var equiposConIntervencionAbierta = abiertas.stream()
                .map(m -> m.getEquipo().getId())
                .collect(Collectors.toSet());
        var equipos = equipoService.listarTodos();

        model.addAttribute("mantenimientos", abiertas);
        model.addAttribute("equipos", equipos);
        model.addAttribute("equiposPorAtender", equipos.stream()
                .filter(equipo -> equipo.getEstado() == EstadoEquipo.FUERA_DE_SERVICIO)
                .filter(equipo -> !equiposConIntervencionAbierta.contains(equipo.getId()))
                .toList());

        return "admin/mantenimientos";
    }

    // REGISTRAR MANTENIMIENTO
    @PostMapping("/admin/mantenimientos/registrar")
    public String registrarMantenimientoAdmin(
            @Valid @ModelAttribute("mantenimientoDTO") MantenimientoDTO dto,
            BindingResult result,
            RedirectAttributes flash) {

        if (result.hasErrors()) {
            flash.addFlashAttribute("mensajeError",
                    result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/admin/mantenimientos";
        }

        try {
            Mantenimiento mantenimiento = new Mantenimiento();
            mantenimiento.setFechaMantenimiento(dto.getFechaMantenimiento());
            mantenimiento.setTipo(dto.getTipo());
            mantenimiento.setDescripcion(dto.getDescripcion());
            mantenimiento.setObservaciones(dto.getObservaciones());

            mantenimientoService.registrarMantenimiento(
                    dto.getEquipoId(), mantenimiento);

            flash.addFlashAttribute("mensajeExito",
                    "Intervención de mantenimiento registrada correctamente.");

        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }

        return "redirect:/admin/mantenimientos";
    }

    // EDITAR MANTENIMIENTO
    @PostMapping("/admin/mantenimientos/{id}/editar")
    public String editarMantenimiento(
            @PathVariable Long id,
            @Valid @ModelAttribute MantenimientoDTO dto,
            BindingResult result,
            RedirectAttributes flash) {

        if (result.hasErrors()) {
            flash.addFlashAttribute("mensajeError",
                    result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/admin/mantenimientos";
        }

        try {
            Mantenimiento datos = new Mantenimiento();
            datos.setFechaMantenimiento(dto.getFechaMantenimiento());
            datos.setTipo(dto.getTipo());
            datos.setDescripcion(dto.getDescripcion());
            datos.setObservaciones(dto.getObservaciones());

            mantenimientoService.actualizarMantenimiento(
                    id, dto.getEquipoId(), datos);

            flash.addFlashAttribute("mensajeExito",
                    "Mantenimiento actualizado correctamente.");

        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }

        return "redirect:/admin/mantenimientos";
    }

    // FINALIZAR INTERVENCIÓN
    @PostMapping("/admin/mantenimientos/{id}/finalizar")
    public String finalizarMantenimiento(
            @PathVariable Long id,
            RedirectAttributes flash) {

        try {
            mantenimientoService.finalizarMantenimiento(id);

            flash.addFlashAttribute("mensajeExito",
                    "Intervención finalizada. El equipo volvió a estado OPERATIVO.");

        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }

        return "redirect:/admin/mantenimientos";
    }

    // ELIMINAR MANTENIMIENTO
    @PostMapping("/admin/mantenimientos/{id}/eliminar")
    public String eliminarMantenimiento(
            @PathVariable Long id,
            RedirectAttributes flash) {

        try {
            mantenimientoService.eliminarMantenimiento(id);

            flash.addFlashAttribute("mensajeExito",
                    "Registro de mantenimiento eliminado correctamente.");

        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }

        return "redirect:/admin/mantenimientos";
    }

    // REPORTE E HISTORIAL POR EQUIPO
    @GetMapping("/admin/reporte-mantenimiento")
    public String reporteMantenimientoAdmin(
            @RequestParam(required = false) Long equipoId,
            Model model) {

        var intervenciones = equipoId == null
                ? mantenimientoService.listarTodos()
                : mantenimientoService.listarPorEquipoId(equipoId);
        model.addAttribute("mantenimientos", intervenciones.stream()
                .filter(m -> m.getEstado() == EstadoMantenimiento.COMPLETADO)
                .toList());

        model.addAttribute("equipos", equipoService.listarTodos());

        model.addAttribute("equiposEnMantenimiento",
                equipoService.listarPorEstado(EstadoEquipo.EN_MANTENIMIENTO));

        model.addAttribute("equiposFueraDeServicio",
                equipoService.listarPorEstado(EstadoEquipo.FUERA_DE_SERVICIO));

        model.addAttribute("equipoIdSeleccionado", equipoId);

        return "admin/reporte-mantenimiento";
    }
}
