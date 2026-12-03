package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.utp.Grupo04.service.TwoStepService;

@Controller
@RequestMapping({ProfileSecurityPaths.CLIENT, ProfileSecurityPaths.ADMIN, ProfileSecurityPaths.TECH})
public class ClientPasswordChangeController {
    private static final String STAGE = ClientPasswordChangeController.class.getName();
    private static final String FORM = "redirect:/cliente/seguridad/paso";
    private final TwoStepService security;

    public ClientPasswordChangeController(TwoStepService security) {
        this.security = security;
    }

    @GetMapping
    public String start(HttpServletRequest request, Model model) {
        clearStage(request);
        model.addAttribute("paso", "ACTUAL");
        return view(request, model);
    }

    @GetMapping("/paso")
    public String form(Authentication auth, HttpServletRequest request, Model model) {
        var stage = ownedStage(request, auth);
        model.addAttribute("paso", !security.isCurrent(stage) ? "ACTUAL"
                : stage.challengeId() == null ? "NUEVA" : "CODIGO");
        return view(request, model);
    }

    @PostMapping("/codigo")
    public String requestCode(Authentication auth, @RequestParam String actual,
                              HttpServletRequest request, RedirectAttributes flash) {
        request.getSession().removeAttribute(STAGE);
        try {
            var stage = security.beginPasswordChange(auth.getName(), actual);
            if (stage == null) {
                flash.addFlashAttribute("passwordChangeResult", "WRONG_PASSWORD");
            } else {
                request.getSession().setAttribute(STAGE, new SessionStage(auth.getName(), stage));
                flash.addFlashAttribute("passwordChangeResult", stage.challengeId() == null ? "PASSWORD_VERIFIED" : "CODE_SENT");
            }
        } catch (InternalAuthenticationServiceException ex) {
            flash.addFlashAttribute("passwordChangeResult", "MAIL_UNAVAILABLE");
        }
        return "redirect:" + ProfileSecurityPaths.security(request) + "/paso";
    }

    @PostMapping("/verificar")
    public String verify(Authentication auth, @RequestParam String codigo,
                         HttpServletRequest request, RedirectAttributes flash) {
        var verified = security.verifyPasswordChange(auth.getName(), ownedStage(request, auth), codigo);
        if (verified != null) request.getSession().setAttribute(STAGE, new SessionStage(auth.getName(), verified));
        flash.addFlashAttribute("passwordChangeResult", verified == null ? "INVALID_CODE" : "PASSWORD_VERIFIED");
        return "redirect:" + ProfileSecurityPaths.security(request) + "/paso";
    }

    @PostMapping("/confirmar")
    public String change(Authentication auth, @RequestParam String nueva, @RequestParam String confirmacion,
                         RedirectAttributes flash, HttpServletRequest request, HttpServletResponse response) {
        var result = security.finishPasswordChange(auth.getName(), ownedStage(request, auth), nueva, confirmacion);
        if (result == TwoStepService.PasswordChangeResult.CHANGED) {
            new SecurityContextLogoutHandler().logout(request, response, auth);
            return "redirect:/login?claveActualizada=true";
        }
        flash.addFlashAttribute("passwordChangeResult", result.name());
        return "redirect:" + ProfileSecurityPaths.security(request) + "/paso";
    }

    @PostMapping("/cancelar")
    public String cancel(HttpServletRequest request) {
        clearStage(request);
        return "redirect:" + ProfileSecurityPaths.profile(request) + "#seguridad";
    }

    private String view(HttpServletRequest request, Model model) {
        String securityPath = ProfileSecurityPaths.security(request);
        model.addAttribute("securityPath", securityPath);
        return ProfileSecurityPaths.CLIENT.equals(securityPath) ? "cliente/seguridad" : "admin/seguridad-password";
    }

    private static void clearStage(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.removeAttribute(STAGE);
    }

    private static TwoStepService.PasswordStage ownedStage(HttpServletRequest request, Authentication auth) {
        var session = request.getSession(false);
        Object stored = session == null ? null : session.getAttribute(STAGE);
        return stored instanceof SessionStage entry && entry.username().equals(auth.getName()) ? entry.stage() : null;
    }

    private record SessionStage(String username, TwoStepService.PasswordStage stage) implements java.io.Serializable {}
}
