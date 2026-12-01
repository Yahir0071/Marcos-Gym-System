package pe.edu.utp.Grupo04.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import pe.edu.utp.Grupo04.model.*;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class ClientProfileTest {
    @Autowired WebApplicationContext context;
    @Autowired UsuarioRepository users;
    @Autowired EntityManager em;

    @Test
    @WithMockUser(username = "perfil-vacio@example.test", roles = "CLIENTE")
    void showsTheAccountAndBillingEmptyStateWithoutASocio() throws Exception {
        Usuario user = new Usuario();
        user.setUsername("perfil-vacio@example.test");
        user.setPassword("unused");
        user.setRol(Rol.CLIENTE);
        users.save(user);
        MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build()
                .perform(get("/cliente/perfil"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Datos personales")))
                .andExpect(content().string(containsString("perfil-vacio@example.test")))
                .andExpect(content().string(containsString("Facturación")))
                .andExpect(content().string(containsString("Aún no hay un pago registrado")))
                .andExpect(content().string(containsString("Seguridad")));
    }

    @Test
    @Transactional
    void profileShowsOnlyOwnLatestConfirmedMembershipPaymentAndUpdatesOnlyThePhone() throws Exception {
        var alice = member("12890345", "alicia-perfil@example.test");
        var other = member("48345123", "otro-perfil@example.test");
        var plan = new Plan();
        plan.setNombre("Plan perfil de prueba");
        plan.setDuracionDias(30);
        plan.setPrecio(89.0);
        em.persist(plan);
        var membership = new Membresia();
        membership.setSocio(alice);
        membership.setPlan(plan);
        membership.setEstado(EstadoMembresia.ACTIVA);
        membership.setFechaInicio(LocalDate.now().minusDays(1));
        membership.setFechaFin(LocalDate.now().plusDays(29));
        em.persist(membership);
        var counter = new Pago();
        counter.setMembresia(membership);
        counter.setMetodoPago("Efectivo");
        counter.setMonto(80.0);
        counter.setFechaPago(LocalDateTime.of(2026, 10, 4, 10, 0));
        em.persist(counter);
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/cliente/perfil").with(user(alice.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Efectivo")))
                .andExpect(content().string(containsString("<details id=\"editar-telefono\">")))
                .andExpect(content().string(not(containsString(">Ver mi membresía</a>"))));
        var paid = order(alice, "MEMBRESIA", "PAGADO", 89.0, 3);
        mvc.perform(get("/cliente/perfil").with(user(alice.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(content().string(containsString("Efectivo")));
        paid.setFechaConfirmacionPago(LocalDateTime.of(2026, 10, 5, 10, 0));
        paid.setCardLast4("4242");
        order(alice, "PRODUCTO", "PAGADO", 180.65, 6);
        order(alice, "MEMBRESIA", "EN_PROCESO", 177.65, 7);
        order(other, "MEMBRESIA", "PAGADO", 153.89, 8);
        mvc.perform(get("/cliente/perfil").with(user(alice.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Plan perfil de prueba")))
                .andExpect(content().string(containsString("Tarjeta simulada •••• 4242")))
                .andExpect(content().string(containsString("05/10/2026")))
                .andExpect(content().string(not(containsString("08/10/2026"))));
        mvc.perform(post("/cliente/perfil/telefono").with(user(alice.getUsuario().getUsername()).roles("CLIENTE"))
                        .param("telefono", "987222111"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/cliente/perfil/telefono").with(user(alice.getUsuario().getUsername()).roles("CLIENTE"))
                        .with(csrf()).param("telefono", "9876543210"))
                .andExpect(flash().attribute("errorTelefono", "Ingresa un teléfono de exactamente 9 dígitos."));
        mvc.perform(get("/cliente/perfil").with(user(alice.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(content().string(containsString("999222111")));
        mvc.perform(post("/cliente/perfil/telefono").with(user(alice.getUsuario().getUsername()).roles("CLIENTE"))
                        .with(csrf()).param("telefono", "987654322").param("dni", other.getDni()))
                .andExpect(redirectedUrl("/cliente/perfil#datos-personales"))
                .andExpect(flash().attribute("telefonoActualizado", true));
        mvc.perform(get("/cliente/perfil").with(user(alice.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(content().string(containsString("987654322")))
                .andExpect(content().string(containsString("12890345")));
        mvc.perform(get("/cliente/perfil").with(user(other.getUsuario().getUsername()).roles("CLIENTE")))
                .andExpect(content().string(not(containsString("987654322"))));
    }

    private Socio member(String dni, String email) {
        var account = new Usuario();
        account.setUsername(email);
        account.setPassword("unused");
        account.setRol(Rol.CLIENTE);
        var member = new Socio();
        member.setUsuario(account);
        member.setDni(dni);
        member.setNombres("Cliente de prueba");
        member.setApellidos("Perfil");
        member.setTelefono("999222111");
        em.persist(member);
        return member;
    }

    private Orden order(Socio member, String type, String state, double total, int day) {
        var order = new Orden();
        order.setReferencia("perfil-orden-" + day);
        order.setSocio(member);
        order.setTipoConcepto(type);
        order.setEstadoPago(state);
        order.setCompradorNombre(member.getNombres());
        order.setCompradorDocTipo("DNI");
        order.setCompradorDocNum(member.getDni());
        order.setCompradorEmail(member.getUsuario().getUsername());
        order.setTotal(total);
        order.setFecha(LocalDateTime.of(2026, 10, day, 10, 0));
        em.persist(order);
        return order;
    }
}
