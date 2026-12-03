package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import pe.edu.utp.Grupo04.service.TwoStepService;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class StaffProfileController {
    private final TwoStepService verification;

    public StaffProfileController(TwoStepService verification) {
        this.verification = verification;
    }

    @GetMapping({"/admin/perfil", "/tecnico/perfil"})
    public String perfil(Authentication authentication, HttpServletRequest request, Model model) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        model.addAttribute("securityPath", "/tecnico/perfil".equals(path) ? ProfileSecurityPaths.TECH : ProfileSecurityPaths.ADMIN);
        model.addAttribute("twoStepEnabled", verification.enabled(authentication.getName()));
        return "admin/perfil";
    }
}
