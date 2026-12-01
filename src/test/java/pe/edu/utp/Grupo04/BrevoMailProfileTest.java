package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "BREVO_SMTP_LOGIN=fixture@example.test",
        "BREVO_SMTP_KEY=fixture-not-a-real-key",
        "BREVO_FROM=sender@example.test"
})
@ActiveProfiles("brevo")
class BrevoMailProfileTest {
    @Autowired Environment environment;
    @Autowired ObjectProvider<JavaMailSender> senders;

    @Test
    void profileConfiguresAuthenticatedSmtpWithRequiredStartTlsWithoutConnecting() {
        var mail = assertInstanceOf(JavaMailSenderImpl.class, senders.getIfAvailable());
        assertEquals("smtp-relay.brevo.com", mail.getHost());
        assertEquals(587, mail.getPort());
        assertEquals("fixture@example.test", mail.getUsername());
        assertEquals("fixture-not-a-real-key", mail.getPassword());
        var smtp = mail.getJavaMailProperties();
        assertEquals("true", smtp.getProperty("mail.smtp.auth"));
        assertEquals("true", smtp.getProperty("mail.smtp.starttls.enable"));
        assertEquals("true", smtp.getProperty("mail.smtp.starttls.required"));
        assertEquals("true", smtp.getProperty("mail.smtp.ssl.checkserveridentity"));
        assertEquals("sender@example.test", environment.getProperty("app.mail.from"));
        assertEquals("false", environment.getProperty("spring.mail.test-connection"));
    }
}
