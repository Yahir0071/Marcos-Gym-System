package pe.edu.utp.Grupo04.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.utp.Grupo04.dto.PromocionDTO;
import pe.edu.utp.Grupo04.model.Promocion;
import pe.edu.utp.Grupo04.service.PromocionService;

@Controller
public class PromocionController {

    private final PromocionService promocionService;

    public PromocionController(PromocionService promocionService) {
        this.promocionService = promocionService;
    }

    // --- VISTA PÚBLICA DE PROMOCIONES ---
    @GetMapping("/promociones")
    public String promocionesPublico(Model model) {
        model.addAttribute("promociones", promocionService.listarVigentes());
        return "public/promociones";
    }

    // --- GESTIÓN ADMINISTRATIVA DE PROMOCIONES ---
    @GetMapping("/admin/promociones")
    public String promocionesAdmin(Model model) {
        model.addAttribute("promociones", promocionService.listarTodas());
        return "admin/promociones";
    }

    @PostMapping("/admin/promociones/guardar")
    public String guardarPromocionAdmin(@Valid @ModelAttribute("promocionDTO") PromocionDTO dto,
                                        BindingResult result,
                                        RedirectAttributes flash) {
        if (result.hasErrors()) {
            flash.addFlashAttribute("mensajeError", result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/admin/promociones";
        }

        if (dto.getFechaInicio() != null && dto.getFechaFin() != null) {
            if (dto.getFechaFin().isBefore(dto.getFechaInicio())) {
                flash.addFlashAttribute("mensajeError", "La fecha de fin no puede ser anterior a la fecha de inicio.");
                return "redirect:/admin/promociones";
            }
        }

        try {
            Promocion promocion = dto.getId() != null
                    ? promocionService.buscarPorId(dto.getId()).orElseGet(Promocion::new)
                    : new Promocion();
            promocion.setTitulo(dto.getTitulo().trim());
            promocion.setCodigo(dto.getCodigo() != null && !dto.getCodigo().isBlank()
                    ? dto.getCodigo().trim().toUpperCase(java.util.Locale.ROOT)
                    : null);
            promocion.setDescripcion(dto.getDescripcion() != null ? dto.getDescripcion().trim() : null);
            promocion.setPorcentajeDescuento(dto.getPorcentajeDescuento());
            promocion.setFechaInicio(dto.getFechaInicio());
            promocion.setFechaFin(dto.getFechaFin());
            promocion.setActiva(dto.getActiva() != null ? dto.getActiva() : true);

            promocionService.guardar(promocion);
            flash.addFlashAttribute("mensajeExito", "Promoción guardada exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }
        return "redirect:/admin/promociones";
    }

    @PostMapping("/admin/promociones/cambiar-estado")
    public String cambiarEstadoPromocionAdmin(@RequestParam Long id,
                                             @RequestParam boolean activa,
                                             RedirectAttributes flash) {
        try {
            promocionService.cambiarEstado(id, activa);
            flash.addFlashAttribute("mensajeExito", activa ? "Promoción activada exitosamente." : "Promoción desactivada exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }
        return "redirect:/admin/promociones";
    }
}
