package pe.edu.utp.Grupo04.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pe.edu.utp.Grupo04.model.PasswordRecoveryToken;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.PasswordRecoveryTokenRepository;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;
import pe.edu.utp.Grupo04.security.LoginAttemptService;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class PasswordRecoveryService {
    private static final Logger LOG = LoggerFactory.getLogger(PasswordRecoveryService.class);
    public static final String RESET_PATH = "/restablecer-contrasena";
    public static final int VALIDITY_MINUTES = 5;
    private static final Duration VALIDITY = Duration.ofMinutes(VALIDITY_MINUTES);
    private static final Duration ADDRESS_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_QUOTA_KEYS = 4096;
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final UsuarioRepository users;
    private final PasswordRecoveryTokenRepository tokens;
    private final PasswordEncoder encoder;
    private final ObjectProvider<JavaMailSender> mail;
    private final TaskExecutor executor;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final String from;
    private final String resetUrl;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Quota> quotas = new HashMap<>();

    public PasswordRecoveryService(UsuarioRepository users, PasswordRecoveryTokenRepository tokens,
                                   PasswordEncoder encoder, ObjectProvider<JavaMailSender> mail,
                                   @Qualifier("passwordRecoveryExecutor") TaskExecutor executor,
                                   PlatformTransactionManager manager, Clock loginClock,
                                   @Value("${app.mail.from:}") String from,
                                   @Value("${app.password-recovery.base-url:}") String baseUrl,
                                   @Value("${app.password-recovery.require-public-origin:false}") boolean requirePublicOrigin,
                                   @Value("${server.port:8080}") int port) {
        this.users = users;
        this.tokens = tokens;
        this.encoder = encoder;
        this.mail = mail;
        this.executor = executor;
        this.transaction = new TransactionTemplate(manager);
        this.clock = loginClock;
        this.from = from;
        this.resetUrl = resetUrl(baseUrl, requirePublicOrigin, port);
        if (this.resetUrl == null) {
            LOG.warn("Password recovery email disabled: configure APP_PASSWORD_RECOVERY_BASE_URL with the public HTTPS origin");
        }
    }

    public void request(String email, String address) {
        if (resetUrl == null || !allow(address)) return;
        try {
            // Database and SMTP results are intentionally not observable in the request.
            executor.execute(() -> send(email));
        } catch (TaskRejectedException ignored) {
            LOG.warn("Password recovery delivery queue rejected a request");
        }
    }

    private void send(String email) {
        JavaMailSender sender = mail.getIfAvailable();
        if (sender == null || from.isBlank()) return;
        var message = transaction.execute(status -> issue(email));
        if (message != null) {
            try {
                sender.send(message);
            } catch (MailException ignored) {
                // The SMTP outcome can be ambiguous. Keep its expiry and do not log recipient or token.
                LOG.warn("Password recovery SMTP delivery failed");
            }
        }
    }

    private SimpleMailMessage issue(String email) {
        Usuario user = users.findForUpdateByUsername(email).orElse(null);
        if (!eligible(user)) return null;
        Instant now = clock.instant();
        var existing = tokens.findById(user.getId()).orElse(null);
        if (available(user, existing, now)) {
            return null;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var token = existing == null ? new PasswordRecoveryToken(user.getId()) : existing;
        token.replace(digest(secret), user, now.plus(VALIDITY));
        if (existing == null) tokens.save(token);

        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getUsername());
        message.setSubject("Restablece tu contraseña de Energy Gym");
        message.setText("Abre este enlace para restablecer tu contraseña:\n" + resetUrl + "?token=" + secret
                + "\n\nEl enlace vence en " + VALIDITY_MINUTES + " minutos. Si no solicitaste el cambio, ignora este correo.");
        return message;
    }

    public static String digestToken(String secret) {
        return secret != null && TOKEN.matcher(secret).matches() ? digest(secret) : null;
    }

    @Transactional(readOnly = true)
    public boolean isAvailable(String digest) {
        Long id = owner(digest);
        if (id == null) return false;
        return available(users.findById(id).orElse(null), tokens.findById(id).orElse(null), digest);
    }

    @Transactional
    public Result reset(String digest, String password) {
        Long id = owner(digest);
        if (id == null) return Result.UNAVAILABLE;
        // Same account-first lock ordering as issuance and existing password changes.
        Usuario user = users.findForUpdateById(id).orElse(null);
        var token = tokens.findById(id).orElse(null);
        if (!available(user, token, digest)) return Result.UNAVAILABLE;
        if (encoder.matches(password, user.getPassword())) return Result.SAME_PASSWORD;
        user.setPassword(encoder.encode(password));
        user.setTokenVersion(user.getTokenVersion() + 1);
        LoginAttemptService.reset(user);
        tokens.delete(token);
        return Result.CHANGED;
    }

    private Long owner(String digest) {
        return digest == null ? null : tokens.findOwnerByDigest(digest).orElse(null);
    }

    private boolean available(Usuario user, PasswordRecoveryToken token, String digest) {
        return available(user, token, clock.instant()) && token.getDigest().equals(digest);
    }

    private static boolean available(Usuario user, PasswordRecoveryToken token, Instant now) {
        return eligible(user) && token != null && token.belongsTo(user) && token.getExpiresAt().isAfter(now);
    }

    private static boolean eligible(Usuario user) {
        return user != null && Boolean.TRUE.equals(user.getActivo()) && user.getRol() == Rol.CLIENTE;
    }

    private synchronized boolean allow(String address) {
        Instant now = clock.instant();
        quotas.values().removeIf(quota -> !quota.until().isAfter(now));
        String addressKey = digest(address);
        Quota ip = quotas.get(addressKey);
        if (ip == null ? quotas.size() >= MAX_QUOTA_KEYS : ip.count() >= 10) return false;
        // Account-level issuance is bounded by the live token inside the locked database transaction.
        quotas.put(addressKey, ip == null ? new Quota(now.plus(ADDRESS_WINDOW), 1) : new Quota(ip.until(), ip.count() + 1));
        return true;
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String resetUrl(String baseUrl, boolean requirePublicOrigin, int port) {
        String origin = baseUrl.strip();
        if (origin.isEmpty()) {
            if (requirePublicOrigin) return null;
            origin = "http://127.0.0.1:" + port;
        }
        URI base = URI.create(origin);
        boolean loopback = "127.0.0.1".equals(base.getHost()) || "localhost".equalsIgnoreCase(base.getHost())
                || "[::1]".equals(base.getHost());
        if (base.getHost() == null || base.getUserInfo() != null || base.getRawQuery() != null || base.getRawFragment() != null
                || !("https".equalsIgnoreCase(base.getScheme()) || ("http".equalsIgnoreCase(base.getScheme()) && loopback))
                || !(base.getRawPath().isEmpty() || "/".equals(base.getRawPath()))) {
            throw new IllegalArgumentException("app.password-recovery.base-url must be an HTTPS origin or an HTTP loopback origin");
        }
        if (requirePublicOrigin && loopback) return null;
        return base.resolve(RESET_PATH).toASCIIString();
    }

    private record Quota(Instant until, int count) {}

    public enum Result { UNAVAILABLE, SAME_PASSWORD, CHANGED }
}
