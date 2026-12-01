package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DemoEnvironmentProfilesTest {
    @Test
    void mailProfilesDoNotChangeTheBaseDataSource() {
        var runner = new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer());
        var baseUrl = new AtomicReference<String>();
        var baseSchemaMode = new AtomicReference<String>();
        runner.run(context -> {
            var environment = context.getEnvironment();
            baseUrl.set(environment.getRequiredProperty("spring.datasource.url"));
            baseSchemaMode.set(environment.getRequiredProperty("spring.jpa.hibernate.ddl-auto"));
        });
        assertNotNull(baseUrl.get());
        assertNotNull(baseSchemaMode.get());
        assertMailConfiguration(runner, "brevo", "smtp-relay.brevo.com", "587", baseUrl.get(), baseSchemaMode.get());
        assertMailConfiguration(runner, "mailpit", "127.0.0.1", "1025", baseUrl.get(), baseSchemaMode.get());
    }

    private static void assertMailConfiguration(ApplicationContextRunner runner, String profile, String host, String port,
                                                String baseUrl, String baseSchemaMode) {
        runner.withPropertyValues("spring.profiles.active=" + profile,
                        "BREVO_SMTP_LOGIN=fixture@example.test", "BREVO_SMTP_KEY=fixture-key", "BREVO_FROM=fixture@example.test")
                .run(context -> {
                    var environment = context.getEnvironment();
                    assertEquals(baseUrl, environment.getRequiredProperty("spring.datasource.url"));
                    assertEquals(baseSchemaMode, environment.getRequiredProperty("spring.jpa.hibernate.ddl-auto"));
                    assertEquals(host, environment.getRequiredProperty("spring.mail.host"));
                    assertEquals(port, environment.getRequiredProperty("spring.mail.port"));
                });
    }
}
