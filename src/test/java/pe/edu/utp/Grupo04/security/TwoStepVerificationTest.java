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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.mail.from=sender@example.test")
class TwoStepVerificationTest {
    private static final String PASSWORD = "test-password-43";
    @Autowired WebApplicationContext context;
    @Autowired UsuarioRepository users;
    @Autowired PasswordEncoder encoder;
    @MockitoBean JavaMailSender mail;

    @Test
    void afterEnrollmentNeitherWebNorApiAuthenticatesBeforeTheCode() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var user = new Usuario();
        user.setUsername(UUID.randomUUID() + "@example.test");
        user.setPassword(encoder.encode(PASSWORD));
        user.setRol(Rol.CLIENTE);
        String email = users.save(user).getUsername();
        var login = mvc.perform(post("/login").with(csrf()).param("username", email).param("password", PASSWORD))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn();
        var prior = (MockHttpSession) login.getRequest().getSession(false);
        String initialSessionId = prior.getId();
        String oldToken = tokenFrom(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"%s"}
                        """.formatted(email, PASSWORD))));

        mvc.perform(post("/cliente/seguridad/dos-pasos/activar/codigo").session(prior).with(csrf())
                        .param("actual", PASSWORD)).andExpect(redirectedUrl("/cliente/seguridad/dos-pasos/paso"));
        mvc.perform(get("/cliente/seguridad/dos-pasos/paso").session(prior)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"actual\""))))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"codigo\"")));
        String enrollmentCode = codeFor(email);
        mvc.perform(post("/cliente/seguridad/dos-pasos/activar/confirmar").session(prior).with(csrf())
                        .param("codigo", enrollmentCode)).andExpect(redirectedUrl("/cliente/perfil#seguridad"));
        assertNotEquals(initialSessionId, prior.getId());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/cliente/perfil").session(prior)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Activada")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Desactivar verificación")));
        clearInvocations(mail);

        var partial = mvc.perform(post("/login").with(csrf()).param("username", email).param("password", PASSWORD))
                .andExpect(redirectedUrl("/login/dos-pasos")).andReturn();
        var pending = (MockHttpSession) partial.getRequest().getSession(false);
        assertNotNull(pending);
        assertNull(pending.getAttribute("SPRING_SECURITY_CONTEXT"));
        mvc.perform(get("/login/dos-pasos").session(pending)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("login-split-left")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("id=\"loginForm\""))));
        mvc.perform(get("/cliente/perfil").session(pending)).andExpect(redirectedUrl("/login"));
        String webCode = codeFor(email);
        var signedIn = mvc.perform(post("/login/dos-pasos").session(pending).with(csrf()).param("codigo", webCode))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn();
        var verifiedSession = (MockHttpSession) signedIn.getRequest().getSession(false);
        clearInvocations(mail);

        var challenge = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","password":"%s"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.challengeId").isNotEmpty()).andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(challenge.getResponse().getContentAsString(), "$.challengeId");
        String proof = """
                {"challengeId":"%s","code":"%s"}
                """.formatted(id, codeFor(email));
        String verifiedToken = tokenFrom(mvc.perform(post("/api/auth/login/confirmar")
                .contentType(MediaType.APPLICATION_JSON).content(proof)));
        mvc.perform(post("/api/auth/login/confirmar").contentType(MediaType.APPLICATION_JSON).content(proof))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.token").doesNotExist());
        clearInvocations(mail);
        mvc.perform(post("/cliente/seguridad/dos-pasos/desactivar/confirmar").session(verifiedSession).with(csrf())
                        .param("codigo", enrollmentCode)).andExpect(redirectedUrl("/cliente/seguridad/dos-pasos"));
        assertTrue(users.findByUsername(email).orElseThrow().isTwoStepEnabled());
        mvc.perform(post("/cliente/seguridad/dos-pasos/desactivar/codigo").session(verifiedSession).with(csrf())
                        .param("actual", PASSWORD)).andExpect(redirectedUrl("/cliente/seguridad/dos-pasos/paso"));
        mvc.perform(get("/cliente/seguridad/dos-pasos/paso").session(verifiedSession)).andExpect(status().isOk());
        String enabledSessionId = verifiedSession.getId();
        mvc.perform(post("/cliente/seguridad/dos-pasos/desactivar/confirmar").session(verifiedSession).with(csrf())
                        .param("codigo", codeFor(email))).andExpect(redirectedUrl("/cliente/perfil#seguridad"));
        clearInvocations(mail);
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", PASSWORD))
                .andExpect(redirectedUrl("/cliente/mi-membresia"));
        assertNotEquals(enabledSessionId, verifiedSession.getId());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + verifiedToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/cliente/perfil").session(verifiedSession)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Desactivada")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Activar verificación")));
        mvc.perform(get("/cliente/perfil").session(prior))
                .andExpect(redirectedUrl("/login?error=sesion_actualizada"));
        verifyNoInteractions(mail);
    }

    @Test
    void reenteringTwoStepSettingsRequiresPasswordAndRejectsTheAbandonedConfirmation() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var user = new Usuario();
        user.setUsername(UUID.randomUUID() + "@example.test");
        user.setPassword(encoder.encode(PASSWORD));
        user.setRol(Rol.CLIENTE);
        String email = users.save(user).getUsername();
        var login = mvc.perform(post("/login").with(csrf()).param("username", email).param("password", PASSWORD))
                .andExpect(redirectedUrl("/cliente/mi-membresia")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        String settings = "/cliente/seguridad/dos-pasos";
        mvc.perform(post(settings + "/activar/codigo").session(session).with(csrf()).param("actual", PASSWORD))
                .andExpect(status().is3xxRedirection());
        String code = codeFor(email);
        mvc.perform(get("/cliente/perfil").session(session)).andExpect(status().isOk());
        mvc.perform(get(settings).session(session)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"actual\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"codigo\""))));
        mvc.perform(post(settings + "/activar/confirmar").session(session).with(csrf()).param("codigo", code))
                .andExpect(redirectedUrl(settings));
        assertFalse(users.findByUsername(email).orElseThrow().isTwoStepEnabled());

        mvc.perform(post(settings + "/activar/codigo").session(session).with(csrf()).param("actual", PASSWORD))
                .andExpect(redirectedUrl(settings + "/paso"));
        mvc.perform(post(settings + "/cancelar").session(session)).andExpect(status().isForbidden());
        mvc.perform(post(settings + "/cancelar").session(session).with(csrf()))
                .andExpect(redirectedUrl("/cliente/perfil#seguridad"));
        mvc.perform(get(settings + "/paso").session(session)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"actual\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"codigo\""))));
        mvc.perform(post(settings + "/activar/confirmar").session(session).with(csrf()).param("codigo", code))
                .andExpect(redirectedUrl(settings));
        assertFalse(users.findByUsername(email).orElseThrow().isTwoStepEnabled());
    }

    private static String tokenFrom(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(result.andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty()).andReturn().getResponse().getContentAsString(), "$.token");
    }

    private String codeFor(String email) {
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        assertArrayEquals(new String[]{email}, message.getValue().getTo());
        var matcher = Pattern.compile("(?<![0-9])[0-9]{6}(?![0-9])").matcher(message.getValue().getText());
        assertTrue(matcher.find());
        return matcher.group();
    }
}
