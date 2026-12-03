package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.utp.Grupo04.security.PendingTwoStepException;
import pe.edu.utp.Grupo04.security.VersionedUserDetails;
import pe.edu.utp.Grupo04.service.TwoStepService;

import java.io.IOException;
import java.util.UUID;

@Controller
public class TwoStepController {
    private static final String SETTINGS_ID = TwoStepController.class.getName();
    private static final String CLIENT_SETTINGS = ProfileSecurityPaths.CLIENT + "/dos-pasos";
    private static final String ADMIN_SETTINGS = ProfileSecurityPaths.ADMIN + "/dos-pasos";
    private static final String TECH_SETTINGS = ProfileSecurityPaths.TECH + "/dos-pasos";
    private final TwoStepService verification;
    private final AuthenticationSuccessHandler success;

    public TwoStepController(TwoStepService verification,
                             @Qualifier("customAuthenticationSuccessHandler") AuthenticationSuccessHandler success) {
        this.verification = verification;
        this.success = success;
    }

    @GetMapping("/login/dos-pasos")
    public String webForm(HttpServletRequest request, Model model) {
        if (webChallenge(request) == null) return "redirect:/login";
        model.addAttribute("pasoCodigoLogin", true);
        return "login";
    }

    @PostMapping("/login/dos-pasos")
    public String webConfirm(@RequestParam String codigo, HttpServletRequest request, HttpServletResponse response,
                             RedirectAttributes flash) throws IOException, ServletException {
        var proof = verification.finishLogin(webChallenge(request), codigo, TwoStepService.Purpose.WEB_LOGIN);
        if (proof == null) {
            flash.addFlashAttribute("errorCodigo", "El código es incorrecto, venció o superó el límite de intentos.");
            return "redirect:/login/dos-pasos";
        }

        request.getSession().removeAttribute(PendingTwoStepException.WEB_CHALLENGE);
        var auth = saveVerifiedSession(proof, request, response);
        success.onAuthenticationSuccess(request, response, auth);
        return null;
    }

    @GetMapping({CLIENT_SETTINGS, ADMIN_SETTINGS, TECH_SETTINGS})
    public String settings(Authentication auth, HttpServletRequest request, Model model) {
        clearSettingsChallenge(request);
        return settingsView(auth, request, model, false);
    }

    @GetMapping({CLIENT_SETTINGS + "/paso", ADMIN_SETTINGS + "/paso", TECH_SETTINGS + "/paso"})
    public String codeStep(Authentication auth, HttpServletRequest request, Model model) {
        return settingsView(auth, request, model, request.getSession().getAttribute(SETTINGS_ID) != null);
    }

    private String settingsView(Authentication auth, HttpServletRequest request, Model model, boolean pending) {
        model.addAttribute("enabled", verification.enabled(auth.getName()));
        model.addAttribute("pending", pending);
        model.addAttribute("twoStepPath", settingsPath(request));
        return ProfileSecurityPaths.CLIENT.equals(ProfileSecurityPaths.security(request)) ? "settings-two-step" : "admin/seguridad-two-step";
    }

    @PostMapping({CLIENT_SETTINGS + "/{action}/codigo", ADMIN_SETTINGS + "/{action}/codigo", TECH_SETTINGS + "/{action}/codigo"})
    public String start(@PathVariable String action, @RequestParam String actual, Authentication auth,
                        HttpServletRequest request, RedirectAttributes flash) {
        if (!validAction(action)) return "redirect:" + settingsPath(request);
        request.getSession().removeAttribute(SETTINGS_ID);
        try {
            UUID id = verification.startToggle(auth.getName(), actual, "activar".equals(action));
            if (id == null) flash.addFlashAttribute("errorCodigo", "No se pudo verificar la contraseña actual.");
            else {
                request.getSession().setAttribute(SETTINGS_ID, id);
                return "redirect:" + settingsPath(request) + "/paso";
            }
        } catch (InternalAuthenticationServiceException ex) {
            flash.addFlashAttribute("errorCodigo", "No pudimos enviar el código ahora. Intenta más tarde.");
        }
        return "redirect:" + settingsPath(request);
    }

    @PostMapping({CLIENT_SETTINGS + "/{action}/confirmar", ADMIN_SETTINGS + "/{action}/confirmar", TECH_SETTINGS + "/{action}/confirmar"})
    public String finish(@PathVariable String action, @RequestParam String codigo, Authentication auth,
                         HttpServletRequest request, HttpServletResponse response, RedirectAttributes flash) {
        var id = (UUID) request.getSession().getAttribute(SETTINGS_ID);
        var proof = validAction(action)
                ? verification.finishToggle(auth.getName(), id, codigo, "activar".equals(action)) : null;
        if (proof != null) {
            request.getSession().removeAttribute(SETTINGS_ID);
            saveVerifiedSession(proof, request, response);
            flash.addFlashAttribute("dosPasosActualizado", "activar".equals(action) ? "Activada" : "Desactivada");
            return "redirect:" + ProfileSecurityPaths.profile(request) + "#seguridad";
        }
        flash.addFlashAttribute("errorCodigo", "El código es incorrecto, venció o superó el límite de intentos.");
        return "redirect:" + settingsPath(request) + (id == null ? "" : "/paso");
    }

    @PostMapping({CLIENT_SETTINGS + "/volver", ADMIN_SETTINGS + "/volver", TECH_SETTINGS + "/volver"})
    public String restart(HttpServletRequest request) {
        clearSettingsChallenge(request);
        return "redirect:" + settingsPath(request);
    }

    @PostMapping({CLIENT_SETTINGS + "/cancelar", ADMIN_SETTINGS + "/cancelar", TECH_SETTINGS + "/cancelar"})
    public String cancelSettings(HttpServletRequest request) {
        clearSettingsChallenge(request);
        return "redirect:" + ProfileSecurityPaths.profile(request) + "#seguridad";
    }

    private static String settingsPath(HttpServletRequest request) {
        return ProfileSecurityPaths.security(request) + "/dos-pasos";
    }

    private static void clearSettingsChallenge(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.removeAttribute(SETTINGS_ID);
    }

    private static Authentication saveVerifiedSession(TwoStepService.Proof proof, HttpServletRequest request,
                                                       HttpServletResponse response) {
        var principal = new VersionedUserDetails(proof.username(), "",
                AuthorityUtils.createAuthorityList("ROLE_" + proof.role()), proof.version());
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(auth, request, response);
        new CsrfAuthenticationStrategy(new HttpSessionCsrfTokenRepository()).onAuthentication(auth, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
        return auth;
    }

    private static boolean validAction(String action) {
        return "activar".equals(action) || "desactivar".equals(action);
    }

    private static UUID webChallenge(HttpServletRequest request) {
        var session = request.getSession(false);
        return session == null ? null : (UUID) session.getAttribute(PendingTwoStepException.WEB_CHALLENGE);
    }
}
