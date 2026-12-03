package pe.edu.utp.Grupo04.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.Grupo04.dto.AuthRequestDTO;
import pe.edu.utp.Grupo04.dto.AuthResponseDTO;
import pe.edu.utp.Grupo04.security.SecurityTokenRevocationManager;
import pe.edu.utp.Grupo04.security.VersionedUserDetails;
import pe.edu.utp.Grupo04.security.ApiSecurityError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pe.edu.utp.Grupo04.security.jwt.JwtService;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import pe.edu.utp.Grupo04.service.TwoStepService;

@RestController
@RequestMapping("/api/auth")
public class AuthRestController {

    private static final Logger LOG = LoggerFactory.getLogger(AuthRestController.class);
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final SecurityTokenRevocationManager revocationManager;
    private final TwoStepService twoStep;

    @Value("${app.jwt.expiration-ms:86400000}")
    private long jwtExpirationMs;

    public AuthRestController(AuthenticationManager authenticationManager,
                              JwtService jwtService,
                              SecurityTokenRevocationManager revocationManager, TwoStepService twoStep) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.revocationManager = revocationManager;
        this.twoStep = twoStep;
    }

    @PostMapping("/login")
    public ResponseEntity<?> autenticarYGenerarToken(@Valid @RequestBody AuthRequestDTO request) {
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword())
            );

            String rol = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .findFirst()
                    .orElse("ROLE_CLIENTE")
                    .replace("ROLE_", "");

            long tokenVersion = authentication.getPrincipal() instanceof VersionedUserDetails principal
                    ? principal.tokenVersion() : revocationManager.getTokenVersion(authentication.getName());
            UUID pending = twoStep.startLogin(authentication.getName(), tokenVersion, TwoStepService.Purpose.API_LOGIN);
            if (pending != null) {
                return ResponseEntity.accepted().body(Map.of("status", "VERIFICATION_REQUIRED", "challengeId", pending));
            }
            return token(authentication.getName(), rol, tokenVersion);
        } catch (InternalAuthenticationServiceException e) {
            LOG.warn("Servicio de autenticación no disponible", e);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                    new ApiSecurityError("SERVICE_UNAVAILABLE", "El inicio de sesión no está disponible en este momento."));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiSecurityError.CREDENTIALS);
        } catch (RuntimeException e) {
            LOG.error("Error al generar el token de acceso", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    new ApiSecurityError("INTERNAL_SERVER_ERROR", "No se pudo completar el inicio de sesión."));
        }
    }

    @PostMapping("/login/confirmar")
    public ResponseEntity<?> confirm(@Valid @RequestBody LoginConfirmation request) {
        var proof = twoStep.finishLogin(request.challengeId(), request.code(), TwoStepService.Purpose.API_LOGIN);
        return proof == null ? ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiSecurityError.CREDENTIALS)
                : token(proof.username(), proof.role(), proof.version());
    }

    private ResponseEntity<AuthResponseDTO> token(String username, String role, long version) {
        return ResponseEntity.ok(new AuthResponseDTO(jwtService.generarToken(username, role, version),
                username, role, jwtExpirationMs));
    }

    public record LoginConfirmation(
            @NotNull(message = "El identificador de verificación es obligatorio") UUID challengeId,
            @NotBlank(message = "El código de verificación es obligatorio") String code) {}

    @GetMapping("/me")
    public ResponseEntity<?> obtenerUsuarioAutenticado(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiSecurityError.UNAUTHORIZED);
        }

        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("username", authentication.getName());
        respuesta.put("autoridades", authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList());
        return ResponseEntity.ok(respuesta);
    }
}
