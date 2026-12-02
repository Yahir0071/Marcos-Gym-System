package pe.edu.utp.Grupo04.security;

import org.springframework.security.core.AuthenticationException;
import java.util.UUID;

public final class PendingTwoStepException extends AuthenticationException {
    public static final String WEB_CHALLENGE = PendingTwoStepException.class.getName();
    private final UUID id;

    public PendingTwoStepException(UUID id) {
        super("Verification required");
        this.id = id;
    }

    public UUID id() { return id; }

    public record WebLogin() {}
}
