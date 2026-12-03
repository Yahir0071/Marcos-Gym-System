package pe.edu.utp.Grupo04.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class RegistrationEmailVerification {
    private static final String STATE = RegistrationEmailVerification.class.getName();
    private static final String THROTTLE = STATE + ".throttle";
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LIFETIME = Duration.ofMinutes(5);
    private static final Duration RESEND = Duration.ofSeconds(60);
    private static final Duration RATE_WINDOW = Duration.ofMinutes(15);
    private static final Pattern EMAIL = Pattern.compile(
            "[a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+)*@"
            + "(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+"
            + "(?:[a-zA-Z]{2,63}|xn--[a-zA-Z0-9-]{2,59})");
    private static final Pattern CODE = Pattern.compile("[0-9]{6}");

    private final ObjectProvider<JavaMailSender> mail;
    private final String from;
    private final byte[] secret;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Window> quotas = new HashMap<>();

    public RegistrationEmailVerification(ObjectProvider<JavaMailSender> mail, Clock loginClock,
                                         @Value("${app.mail.from:}") String from,
                                         @Value("${app.jwt.secret:}") String secret) {
        this.mail = mail;
        this.from = from;
        this.secret = deriveKey(secret);
        this.clock = loginClock;
    }

    private static byte[] deriveKey(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()) {
            return new byte[0];
        }
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return sha256.digest(("registration-email-verification:" + rawSecret).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Email verification key derivation unavailable", ex);
        }
    }

    public static boolean validAddress(String email) {
        return email.length() <= 120 && email.indexOf('@') <= 64 && EMAIL.matcher(email).matches();
    }

    public Outcome send(HttpSession session, String email, String address) {
        if (!validAddress(email)) return Outcome.INVALID_EMAIL;
        var sender = mail.getIfAvailable();
        if (sender == null || from.isBlank() || secret.length == 0) return Outcome.UNAVAILABLE;
        synchronized (WebUtils.getSessionMutex(session)) {
            Instant now = clock.instant();
            if (matches(state(session), email, now, true)) return Outcome.VERIFIED;
            if (session.getAttribute(THROTTLE) instanceof Instant until && until.isAfter(now)) return Outcome.LIMITED;
            // Use the address reported by the servlet, not a client-controlled forwarding header.
            if (!reserve(email, address, now)) return Outcome.LIMITED;
            session.setAttribute(THROTTLE, now.plus(RESEND));
            String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
            UUID id = UUID.randomUUID();
            String plainText = "Tu código de registro en Energy Gym es: " + code
                    + ". Vence en 5 minutos. Si no lo solicitaste, ignora este correo.";
            try {
                MimeMessage mime = sender.createMimeMessage();
                if (mime != null) {
                    var helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
                    helper.setFrom(from);
                    helper.setTo(email);
                    helper.setSubject("⚡ Energy Gym — Código de verificación: " + code);
                    helper.setText(plainText, RegistroEmailNotificacionService.construirHtmlCodigoVerificacion(code));
                    sender.send(mime);
                } else {
                    var message = new SimpleMailMessage();
                    message.setFrom(from);
                    message.setTo(email);
                    message.setSubject("Energy Gym - Verifica tu correo");
                    message.setText(plainText);
                    sender.send(message);
                }
            } catch (MailException | MessagingException ex) {
                return Outcome.UNAVAILABLE;
            }
            session.setAttribute(STATE, new Proof(email, id, digest(id, email, code), clock.instant().plus(LIFETIME), 0, false));
            return Outcome.SENT;
        }
    }

    public boolean confirm(HttpSession session, String email, String code) {
        if (session == null || !validAddress(email)) return false;
        synchronized (WebUtils.getSessionMutex(session)) {
            Proof p = state(session);
            Instant now = clock.instant();
            if (!matches(p, email, now, false) || p.failures >= MAX_ATTEMPTS) return false;
            if (!CODE.matcher(code).matches() || !MessageDigest.isEqual(
                    p.digest.getBytes(StandardCharsets.US_ASCII), digest(p.id, email, code).getBytes(StandardCharsets.US_ASCII))) {
                session.setAttribute(STATE, new Proof(p.email, p.id, p.digest, p.expires, p.failures + 1, false));
                return false;
            }
            session.setAttribute(STATE, new Proof(p.email, p.id, "", now.plus(Duration.ofMinutes(15)), 0, true));
            return true;
        }
    }

    public boolean verified(HttpSession session, String email) {
        return session != null && matches(state(session), email, clock.instant(), true);
    }

    public boolean claim(HttpSession session, String email) {
        if (session == null) return false;
        synchronized (WebUtils.getSessionMutex(session)) {
            if (!verified(session, email)) return false;
            session.removeAttribute(STATE);
            return true;
        }
    }

    private synchronized boolean reserve(String email, String address, Instant now) {
        quotas.values().removeIf(window -> !window.until.isAfter(now));
        String recipient = "recipient:" + email.toLowerCase(Locale.ROOT);
        String source = "source:" + address;
        if (quotas.size() >= 8192 || used(recipient) >= 5 || used(source) >= 12 || used("global") >= 100) return false;
        count(recipient, now.plus(RATE_WINDOW));
        count(source, now.plus(RATE_WINDOW));
        count("global", now.plus(Duration.ofDays(1)));
        return true;
    }

    private int used(String key) {
        Window window = quotas.get(key);
        return window == null ? 0 : window.count;
    }

    private void count(String key, Instant until) {
        Window window = quotas.get(key);
        quotas.put(key, window == null ? new Window(1, until) : new Window(window.count + 1, window.until));
    }

    private static Proof state(HttpSession session) {
        return session.getAttribute(STATE) instanceof Proof proof ? proof : null;
    }

    private static boolean matches(Proof proof, String email, Instant now, boolean verified) {
        return proof != null && proof.verified == verified && email != null && email.equalsIgnoreCase(proof.email) && proof.expires.isAfter(now);
    }

    private String digest(UUID id, String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("registration:" + id + ":" + email + ":" + code)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Email verification unavailable", ex);
        }
    }

    public enum Outcome { INVALID_EMAIL, UNAVAILABLE, VERIFIED, LIMITED, SENT }

    private record Proof(String email, UUID id, String digest, Instant expires, int failures, boolean verified)
            implements java.io.Serializable {}

    private record Window(int count, Instant until) {}
}
