package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import pe.edu.utp.Grupo04.service.PasswordRecoveryService;
import pe.edu.utp.Grupo04.service.RegistrationEmailVerification;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

@Controller
public class PasswordRecoveryController {
    private static final String REQUEST = "/recuperar-contrasena";
    private static final String RESET = PasswordRecoveryService.RESET_PATH;
    private static final String STAGE = PasswordRecoveryController.class.getName();
    private static final String VIEW = "login";
    private final PasswordRecoveryService recovery;

    public PasswordRecoveryController(PasswordRecoveryService recovery) {
        this.recovery = recovery;
    }

    @ModelAttribute
    void protectPage(HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping(REQUEST)
    public String requestForm(Model model) {
        return page(model, "solicitud");
    }

    @PostMapping(REQUEST + "/correo")
    public String fromLogin(@RequestParam(defaultValue = "") String correo, Model model) {
        if (correo.length() <= 120) model.addAttribute("correo", correo);
        return requestForm(model);
    }

    @PostMapping(REQUEST)
    public String requestLink(@RequestParam(defaultValue = "") String correo, Model model, HttpServletRequest request) {
        String email = correo.strip().toLowerCase(Locale.ROOT);
        if (!RegistrationEmailVerification.validAddress(email)) {
            if (correo.length() <= 120) model.addAttribute("correo", correo);
            model.addAttribute("emailError", email.isEmpty() ? "Ingresa tu correo electrónico."
                    : "Ingresa un correo válido, por ejemplo: cliente@ejemplo.com.");
            return requestForm(model);
        }
        recovery.request(email, request.getRemoteAddr());
        return "redirect:" + REQUEST + "/enviado";
    }

    @GetMapping(REQUEST + "/enviado")
    public String sent(Model model) {
        return page(model, "enviado");
    }

    @GetMapping(value = RESET, params = "token")
    public String openLink(@RequestParam String token, HttpServletRequest request) {
        String digest = PasswordRecoveryService.digestToken(token);
        if (digest != null && recovery.isAvailable(digest)) {
            Stage current = stage(request);
            if (current == null || !current.digest().equals(digest)) {
                request.getSession().setAttribute(STAGE, new Stage(digest, UUID.randomUUID().toString()));
            }
        }
        // Never render the shared layout or load resources with the token in the address bar.
        return "redirect:" + RESET;
    }

    @GetMapping(value = RESET, params = "!token")
    public String resetForm(HttpServletRequest request, Model model) {
        Stage stage = stage(request);
        if (stage == null || !recovery.isAvailable(stage.digest())) return page(model, "no-disponible");
        model.addAttribute("formId", stage.formId());
        return page(model, "nueva");
    }

    @PostMapping(RESET)
    public String reset(@RequestParam(defaultValue = "") String formId,
                        @RequestParam(defaultValue = "") String nueva,
                        @RequestParam(defaultValue = "") String confirmacion,
                        HttpServletRequest request, Model model) {
        Stage stage = stage(request);
        if (stage == null || !stage.formId().equals(formId)) {
            return page(model, "no-disponible");
        }
        String passwordError = null;
        if (nueva.strip().length() < 6) passwordError = "Usa al menos 6 caracteres.";
        else if (nueva.getBytes(StandardCharsets.UTF_8).length > 72) passwordError = "La contraseña es demasiado larga.";
        String confirmationError = confirmacion.isEmpty() ? "Confirma tu nueva contraseña."
                : !nueva.equals(confirmacion) ? "Las contraseñas no coinciden." : null;
        if (passwordError != null || confirmationError != null) {
            if (!recovery.isAvailable(stage.digest())) return page(model, "no-disponible");
            model.addAttribute("passwordError", passwordError);
            model.addAttribute("confirmationError", confirmationError);
        } else {
            switch (recovery.reset(stage.digest(), nueva)) {
                case CHANGED -> {
                    clear(request);
                    return "redirect:" + RESET + "/confirmada";
                }
                case UNAVAILABLE -> { return page(model, "no-disponible"); }
                case SAME_PASSWORD -> model.addAttribute("passwordError", "Elige una contraseña distinta de la anterior.");
            }
        }
        model.addAttribute("formId", stage.formId());
        return page(model, "nueva");
    }

    @GetMapping(RESET + "/confirmada")
    public String done(Model model) {
        return page(model, "confirmada");
    }

    private static String page(Model model, String step) {
        model.addAttribute("step", step);
        model.addAttribute("recoveryValidityMinutes", PasswordRecoveryService.VALIDITY_MINUTES);
        return VIEW;
    }

    private static Stage stage(HttpServletRequest request) {
        var session = request.getSession(false);
        return session != null && session.getAttribute(STAGE) instanceof Stage stage ? stage : null;
    }

    private static void clear(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.removeAttribute(STAGE);
    }

    private record Stage(String digest, String formId) implements Serializable {}
}
