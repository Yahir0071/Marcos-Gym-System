package pe.edu.utp.Grupo04.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

public final class WebLoginFeedback extends OncePerRequestFilter {
    private static final String SESSION_KEY = WebLoginFeedback.class.getName();
    private static final Pattern EMAIL = Pattern.compile(
            "[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?"
                    + "(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*");

    private final Clock clock;

    public WebLoginFeedback(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"/login".equals(ApiSecurityError.ruta(request))
                || !("POST".equals(request.getMethod()) || "GET".equals(request.getMethod()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Instant now = clock.instant();
        State state = state(request.getSession(false), now);
        if ("POST".equals(request.getMethod())) {
            if (state.until() != null) {
                response.sendRedirect(request.getContextPath() + "/login");
                return;
            }
            String email = request.getParameter("username");
            if (email == null || email.length() > 254 || !EMAIL.matcher(email.trim()).matches()) {
                response.sendRedirect(request.getContextPath() + "/login?error=formato");
                return;
            }
        } else {
            long seconds = state.until() == null ? 0 : Duration.between(now, state.until()).toSeconds()
                    + (Duration.between(now, state.until()).getNano() == 0 ? 0 : 1);
            request.setAttribute("loginAttemptsLeft", LoginAttemptService.MAX_ATTEMPTS - state.failures());
            request.setAttribute("loginLockSeconds", seconds);
            request.setAttribute("loginLockDisplay", String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
        }
        chain.doFilter(request, response);
    }

    public void onFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException, ServletException {
        if (exception instanceof BadCredentialsException || exception instanceof LockedException) {
            HttpSession session = request.getSession();
            synchronized (WebUtils.getSessionMutex(session)) {
                Instant now = clock.instant();
                State current = state(session, now);
                if (current.until() == null) {
                    int failures = current.failures() + 1;
                    session.setAttribute(SESSION_KEY, new State(failures, failures >= LoginAttemptService.MAX_ATTEMPTS
                            ? now.plus(LoginAttemptService.LOCK_DURATION) : null));
                }
            }
        }
        // Do not save the exception in the session: feedback must not identify the account.
        response.sendRedirect(request.getContextPath() + "/login?error=true");
    }

    public void clear(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            synchronized (WebUtils.getSessionMutex(session)) {
                session.removeAttribute(SESSION_KEY);
            }
        }
    }

    private static State state(HttpSession session, Instant now) {
        if (session != null && session.getAttribute(SESSION_KEY) instanceof State state
                && (state.until() == null || state.until().isAfter(now))) {
            return state;
        }
        return new State(0, null);
    }

    private record State(int failures, Instant until) implements java.io.Serializable {}
}
