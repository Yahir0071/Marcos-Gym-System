package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.repository.PlanRepository;
import pe.edu.utp.Grupo04.repository.SocioRepository;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.mail.from=sender@example.test")
class RegistrationEmailVerificationTest {
    @Autowired WebApplicationContext context;
    @Autowired PlanRepository plans;
    @Autowired UsuarioRepository users;
    @Autowired SocioRepository members;
    @MockitoBean JavaMailSender mail;

    @Test
    void neitherRegistrationAliasCreatesAccountsWithoutMailboxProof() throws Exception {
        var mvc = mvc();
        long plan = plan();
        var session = new MockHttpSession();
        for (String mode : new String[]{"RECEPCION", "ONLINE"}) {
            String path = mode.equals("ONLINE") ? "/registro" : "/registrarse";
            String email = mode.toLowerCase(java.util.Locale.ROOT) + "-unverified@example.test";
            mvc.perform(signup(path, session, plan, email, "20987610", mode))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Verifica tu correo antes de completar el registro.")));
            assertTrue(users.findByUsername(email).isEmpty());
            assertTrue(members.findByUsuarioUsername(email).isEmpty());
        }
        verifyNoInteractions(mail);
    }

    @Test
    void onlyTheVerifiedEmailAndBrowserCanCompleteRegistration() throws Exception {
        var mvc = mvc();
        long plan = plan();
        var session = new MockHttpSession();
        String email = "registration-proof@example.test";
        mvc.perform(post("/registrarse/correo/codigo").session(session).param("email", email))
                .andExpect(status().isForbidden());
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", "socio@dsad"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mail);
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", email))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(false));
        String code = sentCode(email);
        mvc.perform(post("/registrarse/correo/confirmar").session(new MockHttpSession()).with(csrf())
                        .param("email", email).param("codigo", code)).andExpect(status().isBadRequest());
        mvc.perform(post("/registrarse/correo/confirmar").session(session).with(csrf())
                        .param("email", email).param("codigo", code))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true));
        mvc.perform(signup("/registro", session, plan, "changed-registration@example.test", "20987611", "ONLINE"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Verifica tu correo")));
        assertTrue(users.findByUsername("changed-registration@example.test").isEmpty());
        mvc.perform(signup("/registrarse", session, plan, email, "20987611", "RECEPCION"))
                .andExpect(redirectedUrl("/login?preinscrito=true"));
        assertTrue(users.findByUsername(email).isPresent());
        mvc.perform(signup("/registro", session, plan, email, "20987612", "ONLINE"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Verifica tu correo")));
    }

    @Test
    void verifiedEmailAlsoAllowsOnlineRegistration() throws Exception {
        var mvc = mvc();
        var session = new MockHttpSession();
        String email = "registration-online@example.test";
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", email))
                .andExpect(status().isOk());
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", email))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post("/registrarse/correo/confirmar").session(session).with(csrf())
                        .param("email", email).param("codigo", sentCode(email)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true));
        mvc.perform(signup("/registro", session, plan(), email, "20987613", "ONLINE"))
                .andExpect(redirectedUrl("/login?activado=true"));
        assertTrue(users.findByUsername(email).isPresent());
    }

    @Test
    void mailFailureDoesNotVerifyTheEmailOrExposeTransportDetails() throws Exception {
        var mvc = mvc();
        var session = new MockHttpSession();
        String email = "registration-mail-error@example.test";
        doThrow(new org.springframework.mail.MailSendException("internal SMTP detail"))
                .when(mail).send(any(SimpleMailMessage.class));
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", email))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.message").value("No pudimos enviar el código. Intenta de nuevo más tarde."));
        mvc.perform(signup("/registrarse", session, plan(), email, "20987614", "RECEPCION"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Verifica tu correo")));
        assertTrue(users.findByUsername(email).isEmpty());
    }

    private String sentCode(String email) {
        var captured = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(captured.capture());
        assertArrayEquals(new String[]{email}, captured.getValue().getTo());
        var match = java.util.regex.Pattern.compile("\\b[0-9]{6}\\b").matcher(captured.getValue().getText());
        assertTrue(match.find());
        return match.group();
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder signup(
            String path, MockHttpSession session, long plan, String email, String dni, String method) {
        return post(path).session(session).with(csrf()).param("planId", Long.toString(plan)).param("periodo", "MENSUAL")
                .param("metodoPago", method).param("tipoComprobante", "BOLETA").param("nombres", "Cliente")
                .param("apellidos", "Evaluación").param("dni", dni).param("email", email)
                .param("password", "test-password-42").param("confirmPassword", "test-password-42")
                .param("aceptaTerminos", "true");
    }

    private long plan() {
        var plan = new Plan();
        plan.setNombre("Plan de registro de prueba");
        plan.setDuracionDias(30);
        plan.setPrecio(89.0);
        return plans.save(plan).getId();
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
}
