package pe.edu.utp.Grupo04.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.PasswordChangeChallenge;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.PasswordChangeChallengeRepository;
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
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class ClientPasswordChangeService {
    private static final Duration VALIDITY = Duration.ofMinutes(5);
    private static final int MAX_FAILURES = 5;
    private final SecureRandom random = new SecureRandom();
    private final UsuarioRepository users;
    private final PasswordChangeChallengeRepository challenges;
    private final PasswordEncoder encoder;
    private final ObjectProvider<JavaMailSender> mail;
    private final Clock clock;
    private final String from;
    private final byte[] secret;

    public ClientPasswordChangeService(UsuarioRepository users, PasswordChangeChallengeRepository challenges,
                                       PasswordEncoder encoder, ObjectProvider<JavaMailSender> mail,
                                       Clock loginClock, @Value("${app.mail.from:}") String from,
                                       @Value("${app.jwt.secret}") String secret) {
        this.users = users;
        this.challenges = challenges;
        this.encoder = encoder;
        this.mail = mail;
        this.clock = loginClock;
        this.from = from;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public Result requestCode(String username, String currentPassword) {
        Usuario user = authenticateClient(username, currentPassword);
        if (user == null) return Result.WRONG_PASSWORD;
        Instant now = clock.instant();
        if (challenges.findById(user.getId()).filter(c -> c.getExpiresAt().isAfter(now)).isPresent()) {
            return Result.WAIT;
        }
        JavaMailSender sender = mail.getIfAvailable();
        if (sender == null || from.isBlank()) return Result.MAIL_UNAVAILABLE;

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getUsername());
        message.setSubject("Energy Gym - Código de cambio de contraseña");
        message.setText("Tu código es: " + code + ". Vence en 5 minutos. Si no solicitaste el cambio, ignora este correo.");
        try {
            sender.send(message);
        } catch (MailException ex) {
            return Result.MAIL_UNAVAILABLE;
        }
        Instant expiry = clock.instant().plus(VALIDITY).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        challenges.save(new PasswordChangeChallenge(user.getId(), digest(user, code, expiry), expiry));
        return Result.CODE_SENT;
    }

    @Transactional
    public Result change(String username, String currentPassword, String code, String password, String confirmation) {
        Usuario user = authenticateClient(username, currentPassword);
        if (user == null) return Result.WRONG_PASSWORD;
        if (password == null || password.strip().length() < 6 || !fitsBcrypt(password)
                || !password.equals(confirmation) || password.equals(currentPassword)) {
            return Result.INVALID_NEW_PASSWORD;
        }

        PasswordChangeChallenge challenge = challenges.findById(user.getId()).orElse(null);
        if (challenge == null || !challenge.getExpiresAt().isAfter(clock.instant())
                || challenge.getFailures() >= MAX_FAILURES) {
            return Result.INVALID_CODE;
        }
        if (code == null || !code.matches("[0-9]{6}") || !MessageDigest.isEqual(
                digest(user, code, challenge.getExpiresAt()).getBytes(StandardCharsets.US_ASCII),
                challenge.getDigest().getBytes(StandardCharsets.US_ASCII))) {
            challenge.recordFailure();
            return Result.INVALID_CODE;
        }

        user.setPassword(encoder.encode(password));
        user.setTokenVersion(user.getTokenVersion() + 1);
        challenges.delete(challenge);
        return Result.CHANGED;
    }

    private Usuario authenticateClient(String username, String password) {
        Usuario user = users.findForUpdateByUsername(username).orElse(null);
        if (user == null || !Boolean.TRUE.equals(user.getActivo()) || user.getRol() != Rol.CLIENTE
                || LoginAttemptService.isLocked(user, clock.instant())) {
            return null;
        }
        if (password == null || !fitsBcrypt(password) || !encoder.matches(password, user.getPassword())) {
            LoginAttemptService.recordFailure(user, clock.instant());
            return null;
        }
        LoginAttemptService.reset(user);
        return user;
    }

    private static boolean fitsBcrypt(String password) {
        return password.length() <= 72 && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private String digest(Usuario user, String code, Instant expiry) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret, "HmacSHA256"));
            // PostgreSQL stores instants at microsecond precision; bind only epoch seconds.
            String input = "password-change:" + user.getId() + ":" + user.getTokenVersion()
                    + ":" + expiry.getEpochSecond() + ":" + code;
            return HexFormat.of().formatHex(hmac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Password change verification unavailable", ex);
        }
    }

    public enum Result {
        CODE_SENT, WAIT, WRONG_PASSWORD, MAIL_UNAVAILABLE, INVALID_NEW_PASSWORD, INVALID_CODE, CHANGED
    }
}
