package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"spring.datasource.url=jdbc:h2:mem:staff_profile_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver", "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop"})
class StaffProfileViewTest {
    @Autowired MockMvc mvc;
    @Autowired pe.edu.utp.Grupo04.repository.UsuarioRepository usuarios;
    void fixture(String name, String role) {
        if (usuarios.findByUsername(name).isEmpty()) {
            var u = new pe.edu.utp.Grupo04.model.Usuario();
            u.setUsername(name); u.setPassword("fixture");
            u.setRol(pe.edu.utp.Grupo04.model.enums.Rol.valueOf(role));
            usuarios.save(u);
        }
    }
    @Test void staffProfilesAndRestrictions() throws Exception {
        for (String role : new String[]{"ADMINISTRACION", "RECEPCION", "GESTOR_TECNICO"}) {
            String username = role.toLowerCase() + "@example.test";
            fixture(username, role);
            String path = role.equals("GESTOR_TECNICO") ? "/tecnico/perfil" : "/admin/perfil";
            mvc.perform(get(path).with(user(username).roles(role)))
                .andExpect(status().isOk()).andExpect(content().string(containsString(username)))
                .andExpect(content().string(containsString("MI PERFIL")))
                .andExpect(content().string(containsString("href=\"" + path + "\"")));
            String other = role.equals("GESTOR_TECNICO") ? "/admin/perfil" : "/tecnico/perfil";
            mvc.perform(get(other).with(user(username).roles(role))).andExpect(status().isForbidden());
        }
        fixture("cliente", "CLIENTE");
        mvc.perform(get("/admin/perfil").with(user("cliente").roles("CLIENTE"))).andExpect(status().isForbidden());
        mvc.perform(get("/tecnico/perfil").with(user("cliente").roles("CLIENTE"))).andExpect(status().isForbidden());
    }
    @Test void technicianAccountsKeepsNavigation() throws Exception {
        fixture("tecnico", "GESTOR_TECNICO");
        mvc.perform(get("/tecnico/cuentas").with(user("tecnico").roles("GESTOR_TECNICO")))
            .andExpect(status().isOk()).andExpect(content().string(containsString("/tecnico/perfil")))
            .andExpect(content().string(containsString("CUENTAS Y ROLES")));
    }
}
