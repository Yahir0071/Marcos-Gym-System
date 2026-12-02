package pe.edu.utp.Grupo04.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;
import pe.edu.utp.Grupo04.repository.PasswordRecoveryTokenRepository;
import pe.edu.utp.Grupo04.service.PasswordRecoveryService;
import pe.edu.utp.Grupo04.service.TwoStepService;
import org.springframework.transaction.PlatformTransactionManager;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:password-recovery-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.mail.from=sender@example.test"
})
class PasswordRecoveryTest {
    private static final String REQUEST = "/recuperar-contrasena";
    private static final String RESET = "/restablecer-contrasena";
    private static final String DONE = RESET + "/confirmada";
    private static final String OLD = "test anterior";
    private static final String NEW = "test nueva";
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    @Autowired WebApplicationContext context;
    @Autowired UsuarioRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired TwoStepService twoStep;
    @MockitoBean JavaMailSender mail;
    @MockitoBean(name = "loginClock") Clock clock;
    @MockitoBean(name = "passwordRecoveryExecutor") TaskExecutor executor;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(clock.instant()).thenReturn(NOW);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; })
                .when(executor).execute(any(Runnable.class));
    }

    @Test
    void productionWithoutPublicOriginDoesNotQueueRecoveryEmail() {
        var service = new PasswordRecoveryService(users, context.getBean(PasswordRecoveryTokenRepository.class),
                encoder, context.getBeanProvider(JavaMailSender.class), executor,
                context.getBean(PlatformTransactionManager.class), clock, "sender@example.test", " ", true, 8080);

        service.request("client@example.test", "127.0.0.1");

        verifyNoInteractions(executor, mail);
    }

    @Test
    void recoveryStagesReplaceTheFormInsideTheLoginShell() throws Exception {
        for (String path : new String[]{REQUEST, REQUEST + "/enviado", RESET, DONE}) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("login-split-left")))
                    .andExpect(content().string(containsString("bg-login-right")))
                    .andExpect(content().string(not(containsString("id=\"loginForm\""))));
        }
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"text-start mb-3\"")))
                .andExpect(content().string(containsString("id=\"passwordRecoveryLink\"")));
    }

    @Test
    void requestUsesUniformResponseWithoutPersonalDataAndLimitsByAccountAndAddress() throws Exception {
        var client = user(Rol.CLIENTE, true);
        var internal = user(Rol.RECEPCION, true);
        var inactive = user(Rol.CLIENTE, false);
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("¿Olvidaste tu contraseña?")));
        mvc.perform(post(REQUEST + "/correo").with(csrf()).param("correo", client.getUsername()))
                .andExpect(status().isOk()).andExpect(content().string(containsString(client.getUsername())))
                .andExpect(header().doesNotExist("Location"));
        var confirmation = request(client.getUsername().toUpperCase(java.util.Locale.ROOT), "192.0.2.10");
        assertEquals(confirmation, request(client.getUsername(), "192.0.2.11"));
        assertEquals(confirmation, request(internal.getUsername(), "192.0.2.10"));
        assertEquals(confirmation, request(inactive.getUsername(), "192.0.2.10"));
        for (int i = 0; i < 7; i++) assertEquals(confirmation, request("missing" + i + "@example.test", "192.0.2.10"));
        assertEquals(confirmation, request(user(Rol.CLIENTE, true).getUsername(), "192.0.2.10"));
        var message = sentMessage();
        assertArrayEquals(new String[]{client.getUsername()}, message.getTo());
        assertTrue(message.getText().contains("http://127.0.0.1:8080" + RESET + "?token="));
        assertFalse(message.getText().contains("untrusted.example"));
        unchanged(client);
        unchanged(internal);
        unchanged(inactive);
    }

    @Test
    void resetRevokesWebAndJwtAndInvalidatesEveryOpenedCopyButKeepsTwoStep() throws Exception {
        var client = user(Rol.CLIENTE, true);
        var web = (MockHttpSession) mvc.perform(post("/login").with(csrf())
                        .param("username", client.getUsername()).param("password", OLD))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn().getRequest().getSession(false);
        String jwt = JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(client.getUsername(), OLD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        client = users.findById(client.getId()).orElseThrow();
        client.setTwoStepEnabled(true);
        users.saveAndFlush(client);

        request(client.getUsername(), "192.0.2.20");
        URI link = link(sentMessage());
        var first = open(link);
        var other = open(link);
        mvc.perform(submit(first).with(csrf()).param("nueva", NEW).param("confirmacion", NEW))
                .andExpect(redirectedUrl(DONE));
        mvc.perform(get(DONE)).andExpect(status().isOk()).andExpect(content().string(containsString("Contraseña actualizada")));
        mvc.perform(submit(other).with(csrf()).param("nueva", NEW + "2").param("confirmacion", NEW + "2"))
                .andExpect(content().string(containsString("Enlace no disponible")));
        var changed = users.findById(client.getId()).orElseThrow();
        assertEquals(client.getTokenVersion() + 1, changed.getTokenVersion().longValue());
        assertTrue(changed.isTwoStepEnabled());
        assertTrue(encoder.matches(NEW, changed.getPassword()));
        mvc.perform(get("/cliente/seguridad").session(web)).andExpect(redirectedUrl("/login?error=sesion_actualizada"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jwt)).andExpect(status().isUnauthorized());
        mvc.perform(post("/login").with(csrf()).param("username", client.getUsername()).param("password", NEW))
                .andExpect(redirectedUrl("/login/dos-pasos"));
    }

    @Test
    void invalidSubmissionsDoNotConsumeTheLinkAndExpiryIsExclusive() throws Exception {
        var client = user(Rol.CLIENTE, true);
        mvc.perform(post(REQUEST).param("correo", client.getUsername())).andExpect(status().isForbidden());
        mvc.perform(post(REQUEST + "/correo").param("correo", client.getUsername())).andExpect(status().isForbidden());
        mvc.perform(post(REQUEST).with(csrf()).param("correo", "invalid"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Ingresa un correo válido")));
        verifyNoInteractions(mail);
        request(client.getUsername(), "192.0.2.30");
        var session = open(link(sentMessage()));
        mvc.perform(submit(session).param("nueva", NEW).param("confirmacion", NEW))
                .andExpect(status().isForbidden());
        for (String password : new String[]{"short", "é".repeat(37), OLD}) {
            mvc.perform(submit(session).with(csrf()).param("nueva", password).param("confirmacion", password))
                    .andExpect(status().isOk()).andExpect(content().string(containsString("Guardar contraseña")))
                    .andExpect(content().string(not(containsString("value=\"" + password + "\""))));
        }
        mvc.perform(submit(session).with(csrf()).param("nueva", NEW).param("confirmacion", "different"))
                .andExpect(content().string(containsString("Las contraseñas no coinciden.")));
        mvc.perform(get(RESET).session(session.session())).andExpect(content().string(containsString("Guardar contraseña")));
        when(clock.instant()).thenReturn(NOW.plusSeconds(300));
        mvc.perform(submit(session).with(csrf()).param("nueva", NEW).param("confirmacion", NEW))
                .andExpect(content().string(containsString("Enlace no disponible")));
        unchanged(client);
    }

    @Test
    void repeatedRequestsKeepOneLiveLinkUntilFiveMinuteExpiry() throws Exception {
        var client = user(Rol.CLIENTE, true);
        String confirmation = request(client.getUsername(), "192.0.2.110");
        var first = sentMessage();
        when(clock.instant()).thenReturn(NOW.plusSeconds(299));
        assertEquals(confirmation, request(client.getUsername(), "192.0.2.110"));
        verify(mail).send(any(SimpleMailMessage.class));
        open(link(first));
        assertTrue(first.getText().contains("5 minutos"));
        when(clock.instant()).thenReturn(NOW.plusSeconds(300));
        assertEquals(confirmation, request(client.getUsername(), "192.0.2.110"));
        var messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, org.mockito.Mockito.times(2)).send(messages.capture());
        assertNotEquals(link(first), link(messages.getValue()));
    }

    @Test
    void reopeningSameLinkOrUnavailableLinkKeepsTheValidForm() throws Exception {
        var client = user(Rol.CLIENTE, true);
        request(client.getUsername(), "192.0.2.111");
        var link = link(sentMessage());
        var original = open(link);
        mvc.perform(get(link.getRawPath() + "?" + link.getRawQuery()).session(original.session()))
                .andExpect(redirectedUrl(RESET));
        mvc.perform(get(RESET + "?token=expired").session(original.session())).andExpect(redirectedUrl(RESET));
        mvc.perform(submit(original).with(csrf()).param("nueva", NEW).param("confirmacion", NEW))
                .andExpect(redirectedUrl(DONE));
    }

    @Test
    void passwordChangeInvalidatesOutstandingRecoveryLink() throws Exception {
        var client = user(Rol.CLIENTE, true);
        request(client.getUsername(), "192.0.2.40");
        var session = open(link(sentMessage()));
        var stage = twoStep.beginPasswordChange(client.getUsername(), OLD);
        assertEquals(TwoStepService.PasswordChangeResult.CHANGED,
                twoStep.finishPasswordChange(client.getUsername(), stage, NEW, NEW));
        mvc.perform(submit(session).with(csrf()).param("nueva", NEW + "2").param("confirmacion", NEW + "2"))
                .andExpect(content().string(containsString("Enlace no disponible")));
        assertTrue(encoder.matches(NEW, users.findById(client.getId()).orElseThrow().getPassword()));
    }

    private String request(String email, String address) throws Exception {
        mvc.perform(post(REQUEST).with(csrf()).param("correo", email).header("Host", "untrusted.example")
                        .with(req -> { req.setRemoteAddr(address); return req; }))
                .andExpect(redirectedUrl(REQUEST + "/enviado"));
        return mvc.perform(get(REQUEST + "/enviado")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Solicitud recibida")))
                .andExpect(content().string(containsString("Si el correo está asociado a una cuenta activa, recibirás un enlace")))
                .andReturn().getResponse().getContentAsString().replaceAll("(?i)(content|value)=\"[A-Za-z0-9_-]{75,}\"", "csrf");
    }

    private ResetForm open(URI link) throws Exception {
        var result = mvc.perform(get(link.getRawPath() + "?" + link.getRawQuery()))
                .andExpect(redirectedUrl(RESET)).andExpect(header().string("Referrer-Policy", "no-referrer")).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        var form = mvc.perform(get(RESET).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Crea una contraseña nueva")))
                .andReturn().getModelAndView();
        return new ResetForm(session, (String) form.getModel().get("formId"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder submit(ResetForm form) {
        return post(RESET).session(form.session()).param("formId", form.id());
    }

    private record ResetForm(MockHttpSession session, String id) {}

    private SimpleMailMessage sentMessage() {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        return message.getValue();
    }

    private URI link(SimpleMailMessage message) {
        return message.getText().lines().filter(line -> line.startsWith("http")).findFirst().map(URI::create).orElseThrow();
    }

    private Usuario user(Rol role, boolean active) {
        var user = new Usuario();
        user.setUsername(UUID.randomUUID() + "@example.test");
        user.setPassword(encoder.encode(OLD));
        user.setRol(role);
        user.setActivo(active);
        return users.saveAndFlush(user);
    }

    private void unchanged(Usuario snapshot) {
        var actual = users.findById(snapshot.getId()).orElseThrow();
        assertEquals(snapshot.getPassword(), actual.getPassword());
        assertEquals(snapshot.getTokenVersion(), actual.getTokenVersion());
        assertEquals(snapshot.getIntentosFallidos(), actual.getIntentosFallidos());
        assertEquals(snapshot.isTwoStepEnabled(), actual.isTwoStepEnabled());
    }
}
