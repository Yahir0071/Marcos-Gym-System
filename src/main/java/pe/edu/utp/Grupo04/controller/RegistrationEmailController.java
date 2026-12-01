package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.edu.utp.Grupo04.service.RegistrationEmailVerification;

@RestController
@RequestMapping("/registrarse/correo")
public class RegistrationEmailController {
    private final RegistrationEmailVerification verification;

    public RegistrationEmailController(RegistrationEmailVerification verification) {
        this.verification = verification;
    }

    @PostMapping("/codigo")
    public ResponseEntity<Result> send(@RequestParam String email, HttpServletRequest request) {
        return switch (verification.send(request.getSession(), email.strip(), request.getRemoteAddr())) {
            case INVALID_EMAIL -> response(HttpStatus.BAD_REQUEST, false, "Ingresa un correo válido con un dominio completo.");
            case UNAVAILABLE -> response(HttpStatus.SERVICE_UNAVAILABLE, false, "No pudimos enviar el código. Intenta de nuevo más tarde.");
            case LIMITED -> response(HttpStatus.TOO_MANY_REQUESTS, false, "Espera antes de pedir otro código.");
            case VERIFIED -> response(HttpStatus.OK, true, "Correo verificado.");
            case SENT -> response(HttpStatus.OK, false, "Enviamos un código de 6 dígitos. Vence en 5 minutos.");
        };
    }

    @PostMapping("/confirmar")
    public ResponseEntity<Result> confirm(@RequestParam String email, @RequestParam String codigo,
                                          HttpServletRequest request) {
        return verification.confirm(request.getSession(false), email.strip(), codigo.strip())
                ? response(HttpStatus.OK, true, "Correo verificado.")
                : response(HttpStatus.BAD_REQUEST, false, "El código no es válido, venció o superó el límite de intentos.");
    }

    private static ResponseEntity<Result> response(HttpStatus status, boolean verified, String message) {
        return ResponseEntity.status(status).body(new Result(verified, message));
    }

    public record Result(boolean verified, String message) {}
}
