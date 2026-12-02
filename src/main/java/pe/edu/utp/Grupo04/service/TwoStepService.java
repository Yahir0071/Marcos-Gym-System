package pe.edu.utp.Grupo04.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.TwoStepChallenge;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.repository.TwoStepChallengeRepository;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;
import pe.edu.utp.Grupo04.security.LoginAttemptService;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
public class TwoStepService {
    public enum Purpose { WEB_LOGIN, API_LOGIN, ENABLE, DISABLE, CHANGE_PASSWORD }
    public record Proof(String username, String role, long version) {}

    private final UsuarioRepository users;
    private final TwoStepChallengeRepository challenges;
    private final PasswordEncoder encoder;
    private final ObjectProvider<JavaMailSender> mail;
    private final Clock clock;
    private final byte[] secret;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    public TwoStepService(UsuarioRepository users, TwoStepChallengeRepository challenges, PasswordEncoder encoder,
                          ObjectProvider<JavaMailSender> mail, Clock loginClock,
                          @Value("${app.jwt.secret}") String key, @Value("${app.mail.from:}") String from) {
        this.users = users;
        this.challenges = challenges;
        this.encoder = encoder;
        this.mail = mail;
        this.clock = loginClock;
        this.secret = key.getBytes(StandardCharsets.UTF_8);
        this.from = from;
    }

    @Transactional(readOnly = true)
    public boolean enabled(String username) {
        return users.findByUsername(username).map(Usuario::isTwoStepEnabled).orElse(false);
    }

    @Transactional
    public UUID startLogin(String username, long version, Purpose purpose) {
        if (purpose != Purpose.WEB_LOGIN && purpose != Purpose.API_LOGIN) throw new IllegalArgumentException();
        Usuario user = activeUser(username);
        if (user == null || user.getTokenVersion() != version || LoginAttemptService.isLocked(user, clock.instant())) {
            throw new BadCredentialsException("Credentials no longer valid");
        }
        if (!user.isTwoStepEnabled()) return null;
        return issue(user, purpose);
    }

    @Transactional
    public UUID startToggle(String username, String password, boolean enable) {
        Usuario user = activeUser(username);
        if (user == null || user.isTwoStepEnabled() == enable || !verifyPassword(user, password)) return null;
        return issue(user, enable ? Purpose.ENABLE : Purpose.DISABLE);
    }

    @Transactional
    public Proof finishToggle(String username, UUID id, String code, boolean enable) {
        Usuario user = activeUser(username);
        if (user == null || user.isTwoStepEnabled() == enable
                || !consume(user, id, code, enable ? Purpose.ENABLE : Purpose.DISABLE)) return null;
        user.setTwoStepEnabled(enable);
        user.setTokenVersion(user.getTokenVersion() + 1);
        return new Proof(user.getUsername(), user.getRol().name(), user.getTokenVersion());
    }

    @Transactional
    public Proof finishLogin(UUID id, String code, Purpose purpose) {
        if (id == null || (purpose != Purpose.WEB_LOGIN && purpose != Purpose.API_LOGIN)) return null;
        String username = challenges.usernameFor(id).orElse(null);
        if (username == null) return null;
        Usuario user = activeUser(username);
        if (user == null || !user.isTwoStepEnabled() || LoginAttemptService.isLocked(user, clock.instant())
                || !consume(user, id, code, purpose)) return null;
        return new Proof(user.getUsername(), user.getRol().name(), user.getTokenVersion());
    }

    public record PasswordStage(long version, UUID challengeId, java.time.Instant expiresAt)
            implements java.io.Serializable {}

    @Transactional
    public PasswordStage beginPasswordChange(String username, String password) {
        Usuario user = activeUser(username);
        if (user == null || !verifyPassword(user, password)) return null;
        UUID id = user.isTwoStepEnabled() ? issue(user, Purpose.CHANGE_PASSWORD) : null;
        return new PasswordStage(user.getTokenVersion(), id, clock.instant().plus(Duration.ofMinutes(5)));
    }

    @Transactional
    public PasswordStage verifyPasswordChange(String username, PasswordStage stage, String code) {
        Usuario user = activeUser(username);
        if (!validStage(user, stage) || !user.isTwoStepEnabled() || stage.challengeId() == null
                || !consume(user, stage.challengeId(), code, Purpose.CHANGE_PASSWORD)) return null;
        return new PasswordStage(stage.version(), null, clock.instant().plus(Duration.ofMinutes(5)));
    }

    @Transactional
    public PasswordChangeResult finishPasswordChange(String username, PasswordStage stage, String password, String confirmation) {
        Usuario user = activeUser(username);
        if (!validStage(user, stage) || stage.challengeId() != null) return PasswordChangeResult.AUTHORIZATION_REQUIRED;
        if (password == null || password.strip().length() < 6 || !password.equals(confirmation)
                || password.getBytes(StandardCharsets.UTF_8).length > 72 || encoder.matches(password, user.getPassword())) {
            return PasswordChangeResult.INVALID_NEW_PASSWORD;
        }
        user.setPassword(encoder.encode(password));
        user.setTokenVersion(user.getTokenVersion() + 1);
        return PasswordChangeResult.CHANGED;
    }

    public enum PasswordChangeResult { AUTHORIZATION_REQUIRED, INVALID_NEW_PASSWORD, CHANGED }

    public boolean isCurrent(PasswordStage stage) {
        return stage != null && stage.expiresAt().isAfter(clock.instant());
    }

    private boolean validStage(Usuario user, PasswordStage stage) {
        return user != null && isCurrent(stage) && user.getTokenVersion() == stage.version()
                && !LoginAttemptService.isLocked(user, clock.instant());
    }

    private Usuario activeUser(String username) {
        return users.findForUpdateByUsername(username).filter(user -> Boolean.TRUE.equals(user.getActivo())).orElse(null);
    }

    private boolean verifyPassword(Usuario user, String password) {
        if (LoginAttemptService.isLocked(user, clock.instant())) return false;
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(password, user.getPassword())) {
            LoginAttemptService.recordFailure(user, clock.instant());
            return false;
        }
        LoginAttemptService.reset(user);
        return true;
    }

    private UUID issue(Usuario user, Purpose purpose) {
        var previous = challenges.findByUsernameAndPurpose(user.getUsername(), purpose.name()).orElse(null);
        var now = clock.instant();
        if (previous != null && previous.getVersion() == user.getTokenVersion() && previous.getExpiresAt().isAfter(now)) {
            if (previous.getFailures() >= 5) throw new InternalAuthenticationServiceException("Please wait before requesting another code");
            return previous.getId();
        }
        var sender = mail.getIfAvailable();
        if (sender == null || from.isBlank()) throw new InternalAuthenticationServiceException("Mail not configured");
        UUID id = UUID.randomUUID();
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        var expiry = now.plus(Duration.ofMinutes(5)).truncatedTo(ChronoUnit.MICROS);
        String digest = digest(id, purpose, code);
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getUsername());
        message.setSubject("Energy Gym - Código de verificación");
        message.setText("Tu código es: " + code + ". Vence en 5 minutos. Si no lo solicitaste, ignora este correo.");
        try {
            sender.send(message);
        } catch (MailException ex) {
            throw new InternalAuthenticationServiceException("Mail unavailable", ex);
        }
        if (previous != null) {
            challenges.delete(previous);
            challenges.flush();
        }
        challenges.save(new TwoStepChallenge(id, user.getUsername(), purpose.name(), digest, user.getTokenVersion(), expiry));
        return id;
    }

    private boolean consume(Usuario user, UUID id, String code, Purpose purpose) {
        var challenge = challenges.findByUsernameAndPurpose(user.getUsername(), purpose.name()).orElse(null);
        if (id == null || challenge == null || !id.equals(challenge.getId()) || challenge.getFailures() >= 5
                || challenge.getVersion() != user.getTokenVersion() || !challenge.getExpiresAt().isAfter(clock.instant())) return false;
        if (code == null || !code.matches("[0-9]{6}") || !MessageDigest.isEqual(
                digest(id, purpose, code).getBytes(StandardCharsets.US_ASCII),
                challenge.getDigest().getBytes(StandardCharsets.US_ASCII))) {
            challenge.fail();
            return false;
        }
        challenges.delete(challenge);
        return true;
    }

    private String digest(UUID id, Purpose purpose, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("two-step:" + purpose + ":" + id + ":" + code)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Verification unavailable", ex);
        }
    }
}
