package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import org.springframework.mock.web.MockHttpSession;
import java.util.UUID;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.mail.from=sender@example.test")
class StaffProfileSecurityTest {
    @Autowired WebApplicationContext context;
    @Autowired UsuarioRepository users;
    @Autowired PasswordEncoder encoder;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.mail.javamail.JavaMailSender mail;

    @Test
    void staffProfileOffersSecurityControls() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (var role : new Rol[]{Rol.ADMINISTRACION, Rol.RECEPCION, Rol.GESTOR_TECNICO}) {
            verifyControls(mvc, role);
        }
    }

    private void verifyControls(MockMvc mvc, Rol role) throws Exception {
        var user = new Usuario();
        user.setUsername(UUID.randomUUID() + "@example.test");
        user.setPassword(encoder.encode("test-password-43"));
        user.setRol(role);
        users.save(user);
        var login = mvc.perform(post("/login").with(csrf()).param("username", user.getUsername())
                .param("password", "test-password-43")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        String profile = role == Rol.GESTOR_TECNICO ? "/tecnico/perfil" : "/admin/perfil";
        String security = profile + "/seguridad";
        mvc.perform(get(profile).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cambiar contraseña")))
                .andExpect(content().string(containsString("Verificación en dos pasos")))
                .andExpect(content().string(containsString("href=\"" + security + "\"")));
        mvc.perform(get(security).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"" + security + "/codigo\"")));
        mvc.perform(get(security + "/dos-pasos").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"" + security + "/dos-pasos/activar/codigo\"")));
        String settings = security + "/dos-pasos";
        for (String action : new String[]{"activar", "desactivar"}) {
            org.mockito.Mockito.clearInvocations(mail);
            mvc.perform(post(settings + "/" + action + "/codigo").session(session).with(csrf())
                            .param("actual", "test-password-43"))
                    .andExpect(redirectedUrl(settings + "/paso"));
            var message = org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
            org.mockito.Mockito.verify(mail).send(message.capture());
            org.junit.jupiter.api.Assertions.assertArrayEquals(new String[]{user.getUsername()}, message.getValue().getTo());
            var code = java.util.regex.Pattern.compile("(?<![0-9])[0-9]{6}(?![0-9])").matcher(message.getValue().getText());
            org.junit.jupiter.api.Assertions.assertTrue(code.find());
            mvc.perform(post(settings + "/" + action + "/confirmar").session(session).with(csrf())
                            .param("codigo", code.group()))
                    .andExpect(redirectedUrl(profile + "#seguridad"));
            org.junit.jupiter.api.Assertions.assertEquals("activar".equals(action),
                    users.findByUsername(user.getUsername()).orElseThrow().isTwoStepEnabled());
        }
        String other = role == Rol.GESTOR_TECNICO ? "/admin/perfil" : "/tecnico/perfil";
        mvc.perform(get(other + "/seguridad").session(session)).andExpect(status().isForbidden());
        mvc.perform(post(security + "/codigo").session(session).param("actual", "test-password-43"))
                .andExpect(status().isForbidden());
        mvc.perform(post(security + "/codigo").session(session).with(csrf()).param("actual", "test-password-43"))
                .andExpect(redirectedUrl(security + "/paso"));
        mvc.perform(post(security + "/confirmar").session(session).with(csrf())
                        .param("nueva", "test-new-password-55").param("confirmacion", "test-new-password-55"))
                .andExpect(redirectedUrl("/login?claveActualizada=true"));
        org.junit.jupiter.api.Assertions.assertTrue(encoder.matches("test-new-password-55",
                users.findByUsername(user.getUsername()).orElseThrow().getPassword()));
    }
}
