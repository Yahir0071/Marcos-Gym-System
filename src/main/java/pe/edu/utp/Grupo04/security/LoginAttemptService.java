package pe.edu.utp.Grupo04.security;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
public class LoginAttemptService {
    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    private final UsuarioRepository users;

    public LoginAttemptService(UsuarioRepository users) {
        this.users = users;
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Authentication authenticate(AuthenticationManager delegate, Authentication request, Clock clock) {
        Usuario user = users.findForUpdateByUsername(request.getName()).orElse(null);
        if (user == null || Boolean.FALSE.equals(user.getActivo())) {
            return delegate.authenticate(request);
        }

        Instant now = clock.instant();
        if (isLocked(user, now)) {
            throw new LockedException("Temporarily locked");
        }

        try {
            Authentication result = delegate.authenticate(request);
            reset(user);
            return result;
        } catch (BadCredentialsException ex) {
            recordFailure(user, clock.instant());
            throw ex;
        }
    }

    public static boolean isLocked(Usuario user, Instant now) {
        Instant until = user.getBloqueadoHasta();
        return until != null && now.isBefore(until);
    }

    public static void reset(Usuario user) {
        user.setIntentosFallidos(0);
        user.setBloqueadoHasta(null);
    }

    public static void recordFailure(Usuario user, Instant now) {
        int failures = user.getBloqueadoHasta() == null ? user.getIntentosFallidos() + 1 : 1;
        user.setIntentosFallidos(failures);
        user.setBloqueadoHasta(failures >= MAX_ATTEMPTS ? now.plus(LOCK_DURATION) : null);
    }
}
