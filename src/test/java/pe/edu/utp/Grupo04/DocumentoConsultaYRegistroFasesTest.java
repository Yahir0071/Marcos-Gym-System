package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.Grupo04.dto.DocumentoConsultaResponse;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.repository.PlanRepository;
import pe.edu.utp.Grupo04.service.DocumentoApiService;

import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.mail.from=sender@example.test")
class DocumentoConsultaYRegistroFasesTest {

    @Autowired WebApplicationContext context;
    @Autowired PlanRepository planRepository;
    @MockitoBean DocumentoApiService documentoApiService;
    @MockitoBean JavaMailSender mailSender;

    @Test
    void endpointsPublicosDniYRucRespondenSinAutenticacionYConFallback() throws Exception {
        var mvc = mvc();
        when(documentoApiService.consultarDni(eq("72563123"), anyString()))
                .thenReturn(new DocumentoApiService.ResultadoConsulta(
                        HttpStatus.OK,
                        DocumentoConsultaResponse.dniEncontrado("72563123", "JUAN CARLOS", "PEREZ LOPEZ", "PEREZ", "LOPEZ")
                ));
        when(documentoApiService.consultarRuc(eq("20601234567"), anyString()))
                .thenReturn(new DocumentoApiService.ResultadoConsulta(
                        HttpStatus.OK,
                        DocumentoConsultaResponse.rucEncontrado("20601234567", "FITNESS ATE S.A.C.", "ACTIVO", "HABIDO")
                ));
        when(documentoApiService.consultarDni(eq("99999999"), anyString()))
                .thenReturn(new DocumentoApiService.ResultadoConsulta(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        DocumentoConsultaResponse.noDisponible("DNI", "99999999",
                                "Sin conexión con RENIEC. Ingresa tus datos manualmente.")
                ));

        mvc.perform(get("/api/public/consulta-dni/72563123"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.encontrado").value(true))
                .andExpect(jsonPath("$.nombres").value("JUAN CARLOS"))
                .andExpect(jsonPath("$.apellidos").value("PEREZ LOPEZ"));

        mvc.perform(get("/api/public/consulta-ruc/20601234567"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encontrado").value(true))
                .andExpect(jsonPath("$.razonSocial").value("FITNESS ATE S.A.C."));

        mvc.perform(get("/api/public/consulta-dni/99999999"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.encontrado").value(false))
                .andExpect(jsonPath("$.manualPermitido").value(true));
    }

    @Test
    void vistaRegistroRenderizaCuatroFasesResumenResponsivoYBotonValidarDni() throws Exception {
        Plan plan = crearPlan("Plan Smart Plus", 129.0);
        var mvc = mvc();

        mvc.perform(get("/registrarse").param("planId", plan.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("wizardStep1")))
                .andExpect(content().string(containsString("wizardStep2")))
                .andExpect(content().string(containsString("wizardStep3")))
                .andExpect(content().string(containsString("wizardStep4")))
                .andExpect(content().string(containsString("btnValidarDni")))
                .andExpect(content().string(containsString("btnValidarRuc")))
                .andExpect(content().string(containsString("/api/public/consulta-dni/")))
                .andExpect(content().string(containsString("summaryDetailsCollapse")))
                .andExpect(content().string(containsString("PLAN SMART PLUS")))
                .andExpect(content().string(not(containsString("DOCUMENTO_API_TOKEN"))));
    }

    @Test
    void erroresDeValidacionRegresanALaFaseCorrespondienteYPermitenCompletarConFactura() throws Exception {
        Plan plan = crearPlan("Plan Smart Anual", 149.0);
        var mvc = mvc();
        var session = new MockHttpSession();
        String email = "fases-factura@example.test";

        // Error Fase 1 (cupón inválido)
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "TRIMESTRAL")
                        .param("cupon", "CUPON_INVALIDO")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "74125896")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "BOLETA").param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"1\"")));

        // Error Fase 2 (DNI inválido)
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "MENSUAL")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "123")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "BOLETA").param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"2\"")));

        // Error Fase 2 (celular no empieza con 9)
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "MENSUAL")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "74125896")
                        .param("telefono", "887654321")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "BOLETA").param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"2\"")))
                .andExpect(content().string(containsString("comenzar con 9")));

        // Error Fase 2 (menor de 18 años)
        String fechaMenor = java.time.LocalDate.now(pe.edu.utp.Grupo04.service.TarifaInscripcion.ZONA_LIMA).minusYears(16).toString();
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "MENSUAL")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "74125896")
                        .param("telefono", "987654321")
                        .param("fechaNacimiento", fechaMenor)
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "BOLETA").param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"2\"")))
                .andExpect(content().string(containsString("mayor de edad")));

        // Error Fase 3 (contraseñas no coinciden)
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "MENSUAL")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "74125896")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "OtraClave")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "BOLETA").param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"3\"")));

        // Error Fase 4 (factura sin RUC válido)
        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "ANUAL")
                        .param("nombres", "Ana").param("apellidos", "Torres").param("dni", "74125896")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "FACTURA")
                        .param("rucFactura", "123").param("razonSocialFactura", "")
                        .param("aceptaTerminos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-paso-error=\"4\"")));

        // Flujo completo exitoso con código 2FA (Persona 1) + cupón + FACTURA con RUC
        mvc.perform(post("/registrarse/correo/codigo").session(session).with(csrf()).param("email", email))
                .andExpect(status().isOk());
        var captor = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        var matcher = Pattern.compile("\\b[0-9]{6}\\b").matcher(captor.getValue().getText());
        assertTrue(matcher.find());
        String codigo = matcher.group();

        mvc.perform(post("/registrarse/correo/confirmar").session(session).with(csrf())
                        .param("email", email).param("codigo", codigo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        mvc.perform(post("/registrarse").session(session).with(csrf())
                        .param("planId", plan.getId().toString())
                        .param("periodo", "ANUAL")
                        .param("cupon", "APERTURA10")
                        .param("nombres", "Ana Maria").param("apellidos", "Torres Quispe").param("dni", "74125896")
                        .param("email", email).param("password", "ClaveSegura2026").param("confirmPassword", "ClaveSegura2026")
                        .param("metodoPago", "ONLINE").param("tipoComprobante", "FACTURA")
                        .param("rucFactura", "20601234567").param("razonSocialFactura", "FITNESS ATE S.A.C.")
                        .param("aceptaTerminos", "true"))
                .andExpect(redirectedUrl("/login?activado=true"));
    }

    private Plan crearPlan(String nombre, double precio) {
        Plan plan = new Plan();
        plan.setNombre(nombre);
        plan.setDescripcion("Acceso total a zona de fuerza y cardio");
        plan.setDuracionDias(30);
        plan.setPrecio(precio);
        plan.setActivo(true);
        return planRepository.save(plan);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
}
