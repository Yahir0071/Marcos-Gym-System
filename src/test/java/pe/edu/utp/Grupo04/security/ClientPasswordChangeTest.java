package pe.edu.utp.Grupo04.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.mockito.ArgumentCaptor;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest(properties = "app.mail.from=sender@example.test")
class ClientPasswordChangeTest {
    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UsuarioRepository users;

    @Test
    @WithMockUser(username = "password-form@example.test", roles = "CLIENTE")
    void clientCanOpenPasswordChangeForm() throws Exception {
        var user = new Usuario();
        user.setUsername("password-form@example.test");
        user.setPassword("not-used-by-mock-login");
        user.setRol(Rol.CLIENTE);
        users.save(user);
        mvc().perform(get("/cliente/seguridad"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cambiar contraseña")));
    }

    @Autowired
    private PasswordEncoder encoder;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "loginClock")
    private Clock clock;

    private static final String OLD_PASSWORD = "anterior-123";
    private static final String NEW_PASSWORD = "nueva-456";
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    @Test
    void changesPasswordOnceAndRevokesExistingSessionsAndJwt() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        MockHttpSession first = signIn(mvc, email);
        MockHttpSession other = signIn(mvc, email);
        String jwt = com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"username":"%s","password":"%s"}
                                """.formatted(email, OLD_PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");

        mvc.perform(post("/cliente/seguridad/codigo").session(first).param("actual", OLD_PASSWORD))
                .andExpect(status().isForbidden());
        mvc.perform(post("/cliente/seguridad/codigo").session(first).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "PASSWORD_VERIFIED"));
        verifyNoInteractions(mail);
        var confirm = post("/cliente/seguridad/confirmar").session(first).with(csrf())
                .param("nueva", NEW_PASSWORD)
                .param("confirmacion", NEW_PASSWORD);
        mvc.perform(confirm).andExpect(redirectedUrl("/login?claveActualizada=true"));
        assertTrue(first.isInvalid());
        mvc.perform(get("/cliente/seguridad").session(other))
                .andExpect(redirectedUrl("/login?error=sesion_actualizada"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", OLD_PASSWORD))
                .andExpect(redirectedUrl("/login?error=true"));
        MockHttpSession fresh = (MockHttpSession) mvc.perform(post("/login").with(csrf())
                        .param("username", email).param("password", NEW_PASSWORD))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn().getRequest().getSession(false);
        mvc.perform(post("/cliente/seguridad/confirmar").session(fresh).with(csrf())
                        .param("nueva", "tercera-789")
                        .param("confirmacion", "tercera-789"))
                .andExpect(flash().attribute("passwordChangeResult", "AUTHORIZATION_REQUIRED"));
    }

    @Test
    void expiredCodeCannotChangePasswordAndRequestsAreLimited() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        MockHttpSession session = signIn(mvc, email);
        var enrolled = users.findByUsername(email).orElseThrow();
        enrolled.setTwoStepEnabled(true);
        users.save(enrolled);
        String code = sendCode(mvc, session, email);
        mvc.perform(get("/cliente/seguridad/paso").session(session))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"password-new\""))));
        mvc.perform(post("/cliente/seguridad/confirmar").session(session).with(csrf())
                        .param("nueva", NEW_PASSWORD).param("confirmacion", NEW_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "AUTHORIZATION_REQUIRED"));
        mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "CODE_SENT"));
        verifyNoMoreInteractions(mail);
        when(clock.instant()).thenReturn(NOW.plusSeconds(300));
        mvc.perform(post("/cliente/seguridad/verificar").session(session).with(csrf()).param("codigo", code))
                .andExpect(flash().attribute("passwordChangeResult", "INVALID_CODE"));
        assertTrue(encoder.matches(OLD_PASSWORD, users.findByUsername(email).orElseThrow().getPassword()));
        clearInvocations(mail);
        String fresh = sendCode(mvc, session, email);
        mvc.perform(post("/cliente/seguridad/verificar").session(session).with(csrf()).param("codigo", fresh))
                .andExpect(flash().attribute("passwordChangeResult", "PASSWORD_VERIFIED"));
        mvc.perform(get("/cliente/seguridad/paso").session(session))
                .andExpect(content().string(containsString("id=\"password-new\"")));
        mvc.perform(post("/cliente/seguridad/confirmar").session(session).with(csrf())
                        .param("nueva", NEW_PASSWORD).param("confirmacion", NEW_PASSWORD))
                .andExpect(redirectedUrl("/login?claveActualizada=true"));
    }

    @Test
    void wrongCurrentPasswordSharesTheAccountLock() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        MockHttpSession session = signIn(mvc, email);
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", "incorrecta"))
                    .andExpect(flash().attribute("passwordChangeResult", "WRONG_PASSWORD"));
        }
        mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "WRONG_PASSWORD"));
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", OLD_PASSWORD))
                .andExpect(redirectedUrl("/login?error=true"));
        verifyNoInteractions(mail);
    }

    @Test
    void bearerAloneCannotOpenPortalPasswordForm() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        String jwt = com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"username":"%s","password":"%s"}
                                """.formatted(email, OLD_PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        mvc.perform(get("/cliente/seguridad").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isForbidden());
    }

    @Test
    void reenteringFromProfileRequiresTheCurrentPasswordAgain() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        MockHttpSession session = signIn(mvc, email);
        mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "PASSWORD_VERIFIED"));
        mvc.perform(get("/cliente/perfil").session(session)).andExpect(status().isOk());
        mvc.perform(get("/cliente/seguridad").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"request-current\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"password-new\""))));
        mvc.perform(post("/cliente/seguridad/confirmar").session(session).with(csrf())
                        .param("nueva", NEW_PASSWORD).param("confirmacion", NEW_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "AUTHORIZATION_REQUIRED"));
        assertTrue(encoder.matches(OLD_PASSWORD, users.findByUsername(email).orElseThrow().getPassword()));
    }

    @Test
    void cancelInvalidatesTheStageEvenIfTheContinuationUrlIsReopened() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        String email = createClient();
        MockMvc mvc = mvc();
        MockHttpSession session = signIn(mvc, email);
        mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(redirectedUrl("/cliente/seguridad/paso"));
        mvc.perform(post("/cliente/seguridad/cancelar").session(session).with(csrf()))
                .andExpect(redirectedUrl("/cliente/perfil#seguridad"));
        mvc.perform(get("/cliente/seguridad/paso").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"request-current\"")));
        mvc.perform(post("/cliente/seguridad/confirmar").session(session).with(csrf())
                        .param("nueva", NEW_PASSWORD).param("confirmacion", NEW_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "AUTHORIZATION_REQUIRED"));
    }

    private String sendCode(MockMvc mvc, MockHttpSession session, String email) throws Exception {
        mvc.perform(post("/cliente/seguridad/codigo").session(session).with(csrf()).param("actual", OLD_PASSWORD))
                .andExpect(flash().attribute("passwordChangeResult", "CODE_SENT"));
        var mailCapture = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(mailCapture.capture());
        assertArrayEquals(new String[]{email}, mailCapture.getValue().getTo());
        var matcher = java.util.regex.Pattern.compile("(?<![0-9])[0-9]{6}(?![0-9])")
                .matcher(mailCapture.getValue().getText());
        assertTrue(matcher.find());
        return matcher.group();
    }

    private String createClient() {
        var user = new Usuario();
        user.setUsername(UUID.randomUUID() + "@example.test");
        user.setPassword(encoder.encode(OLD_PASSWORD));
        user.setRol(Rol.CLIENTE);
        return users.save(user).getUsername();
    }

    private MockHttpSession signIn(MockMvc mvc, String email) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf())
                        .param("username", email).param("password", OLD_PASSWORD))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn().getRequest().getSession(false);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
}
