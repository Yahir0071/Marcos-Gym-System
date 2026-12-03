package pe.edu.utp.Grupo04;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import pe.edu.utp.Grupo04.model.Equipo;
import pe.edu.utp.Grupo04.model.Mantenimiento;
import pe.edu.utp.Grupo04.model.Membresia;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.model.RegistroAfluencia;
import pe.edu.utp.Grupo04.model.Socio;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.EstadoEquipo;
import pe.edu.utp.Grupo04.model.enums.EstadoMantenimiento;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import pe.edu.utp.Grupo04.model.enums.FranjaHoraria;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.EquipoRepository;
import pe.edu.utp.Grupo04.repository.MantenimientoRepository;
import pe.edu.utp.Grupo04.repository.MembresiaRepository;
import pe.edu.utp.Grupo04.repository.PagoRepository;
import pe.edu.utp.Grupo04.repository.PlanRepository;
import pe.edu.utp.Grupo04.repository.ProductoRepository;
import pe.edu.utp.Grupo04.repository.RegistroAfluenciaRepository;
import pe.edu.utp.Grupo04.repository.SocioRepository;
import pe.edu.utp.Grupo04.repository.SolicitudCongelamientoRepository;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:joseph_ui_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
public class InterfazRolesYSeguridadViewTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SocioRepository socioRepository;
    @Autowired
    private UsuarioRepository usuarioRepository;
    @Autowired
    private PlanRepository planRepository;
    @Autowired
    private MembresiaRepository membresiaRepository;
    @Autowired
    private PagoRepository pagoRepository;
    @Autowired
    private RegistroAfluenciaRepository afluenciaRepository;
    @Autowired
    private SolicitudCongelamientoRepository congelamientoRepository;
    @Autowired
    private ProductoRepository productoRepository;

    @Test
    void flujoDeEquiposIdentificaLaPaginaActualYConservaLasAccionesPrincipales() throws Exception {
        var admin = sessionWithRole("admin-equipos", "ADMINISTRACION");
        var urls = List.of("/admin/equipos", "/admin/mantenimientos", "/admin/reporte-mantenimiento");
        var actions = List.of("data-bs-target=\"#modalNuevoEquipo\"",
                "data-bs-target=\"#modalRegistrarMantenimiento\"", "onclick=\"window.print()\"");
        for (int page = 0; page < urls.size(); page++) {
            var html = mockMvc.perform(get(urls.get(page)).session(admin))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(actions.get(page))))
                    .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            var nav = java.util.regex.Pattern.compile("<nav[^>]*aria-label=\"Gestión de equipos\"[^>]*>(.*?)</nav>",
                    java.util.regex.Pattern.DOTALL).matcher(html);
            org.junit.jupiter.api.Assertions.assertTrue(nav.find(), "Falta navegación en " + urls.get(page));
            for (int link = 0; link < urls.size(); link++) {
                var anchor = java.util.regex.Pattern.compile("<a\\b[^>]*href=\"" + urls.get(link) + "\"[^>]*>")
                        .matcher(nav.group(1));
                org.junit.jupiter.api.Assertions.assertTrue(anchor.find(), "Falta enlace a " + urls.get(link));
                assertEquals(page == link, anchor.group().contains("aria-current=\"page\""));
            }
        }
    }

    @Autowired
    private EquipoRepository equipoRepository;
    @Autowired
    private MantenimientoRepository mantenimientoRepository;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void mantenimientoSeparaEquiposPorAtenderDeIntervencionesAbiertasYDelHistorial() throws Exception {
        var admin = sessionWithRole("admin-equipos", "ADMINISTRACION");
        var pendiente = equipoRepository.save(new Equipo(null, "Remo detenido", "EQ-FLUJO-01", EstadoEquipo.FUERA_DE_SERVICIO));
        var activo = equipoRepository.save(new Equipo(null, "Banco en revisión", "EQ-FLUJO-02", EstadoEquipo.FUERA_DE_SERVICIO));
        var operativo = equipoRepository.save(new Equipo(null, "Bicicleta operativa", "EQ-FLUJO-03", EstadoEquipo.OPERATIVO));
        var fecha = LocalDate.now();
        var cerrada = mantenimientoRepository.save(new Mantenimiento(null, pendiente, fecha,
                "Correctivo", "Trabajo correctivo cerrado", null, EstadoMantenimiento.COMPLETADO, fecha));
        var enProceso = mantenimientoRepository.save(new Mantenimiento(null, activo, fecha,
                "Correctivo", "Trabajo correctivo abierto", null, EstadoMantenimiento.EN_PROCESO, null));
        var programada = mantenimientoRepository.save(new Mantenimiento(null, operativo, fecha,
                "Preventivo", "Revisión preventiva programada", null, EstadoMantenimiento.PROGRAMADO, null));
        mantenimientoRepository.save(new Mantenimiento(null, pendiente, fecha,
                "Preventivo", "Revisión histórica aún abierta", null, EstadoMantenimiento.PROGRAMADO, null));
        var sinAbierta = equipoRepository.save(new Equipo(null, "Elíptica detenida", "EQ-FLUJO-04", EstadoEquipo.FUERA_DE_SERVICIO));
        mantenimientoRepository.save(new Mantenimiento(null, sinAbierta, fecha,
                "Correctivo", "Cierre sin retorno al servicio", null, EstadoMantenimiento.COMPLETADO, fecha));

        var html = mockMvc.perform(get("/admin/mantenimientos").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Trabajo correctivo abierto")))
                .andExpect(content().string(containsString("Revisión preventiva programada")))
                .andExpect(content().string(containsString("/admin/mantenimientos/" + enProceso.getId() + "/finalizar")))
                .andExpect(content().string(containsString("/admin/mantenimientos/" + programada.getId() + "/editar")))
                .andExpect(content().string(not(containsString("Trabajo correctivo cerrado"))))
                .andExpect(content().string(not(containsString("Cierre sin retorno al servicio"))))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var porAtender = java.util.regex.Pattern.compile("<section id=\"equipos-por-atender\"[^>]*>(.*?)</section>",
                java.util.regex.Pattern.DOTALL).matcher(html);
        org.junit.jupiter.api.Assertions.assertTrue(porAtender.find(), "Falta la sección Por atender");
        var cola = porAtender.group(1);
        org.junit.jupiter.api.Assertions.assertTrue(cola.contains(sinAbierta.getCodigo()));
        org.junit.jupiter.api.Assertions.assertFalse(cola.contains(activo.getCodigo()));
        org.junit.jupiter.api.Assertions.assertFalse(cola.contains(pendiente.getCodigo()));
        org.junit.jupiter.api.Assertions.assertFalse(cola.contains(operativo.getCodigo()));
        mockMvc.perform(get("/admin/reporte-mantenimiento").param("equipoId", cerrada.getEquipo().getId().toString()).session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Trabajo correctivo cerrado")))
                .andExpect(content().string(not(containsString("Revisión histórica aún abierta"))));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void inventarioAbreElHistorialDelEquipoEnElReporte() throws Exception {
        var admin = sessionWithRole("admin-equipos", "ADMINISTRACION");
        var equipo = equipoRepository.save(new Equipo(null, "Remo de prueba", "EQ-TEST-FLUJO", EstadoEquipo.OPERATIVO));
        var report = "/admin/reporte-mantenimiento";
        mockMvc.perform(get("/admin/equipos").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"" + report + "?equipoId=" + equipo.getId() + "#historial-equipo\"")));
        mockMvc.perform(get(report).param("equipoId", equipo.getId().toString()).session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"historial-equipo\"")))
                .andExpect(content().string(containsString("href=\"" + report + "\" class=\"btn btn-outline\">VER REPORTE GENERAL")));
        mockMvc.perform(get(report).session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"historial-equipo\""))));
    }

    @Test
    void guardadoYCatalogoResuelvenNombresDeArchivosYUrls() throws Exception {
        var admin = sessionWithRole("admin-imagenes", "ADMINISTRACION");
        mockMvc.perform(post("/admin/productos/guardar").session(admin).with(csrf())
                        .param("nombre", "Producto con archivo").param("precio", "20").param("stock", "4")
                        .param("categoria", "OTROS").param("imagenUrl", "/img/Muñequera.webp"))
                .andExpect(redirectedUrl("/admin/productos"))
                .andExpect(flash().attributeExists("mensajeExito"));
        mockMvc.perform(post("/admin/productos/guardar").session(admin).with(csrf())
                        .param("nombre", "Producto con URL").param("precio", "20").param("stock", "4")
                        .param("categoria", "OTROS").param("imagenUrl", "https://example.com/foto.webp"))
                .andExpect(redirectedUrl("/admin/productos"))
                .andExpect(flash().attributeExists("mensajeExito"));

        var productos = productoRepository.findAll().stream()
                .filter(producto -> producto.getNombre().startsWith("Producto con "))
                .toList();
        try {
            assertEquals(List.of("Muñequera.webp", "https://example.com/foto.webp"),
                    productos.stream().map(producto -> producto.getImagenUrl()).sorted().toList());
            mockMvc.perform(get("/productos"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("/img/productos/Muñequera.webp")))
                    .andExpect(content().string(containsString("https://example.com/foto.webp")));
            mockMvc.perform(get("/admin/productos").session(admin))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-imagen=\"Muñequera.webp\"")));
            mockMvc.perform(get("/admin/productos").session(sessionWithRole("recepcion-inventario", "RECEPCION")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("product-item-card")))
                    .andExpect(content().string(containsString("SOLO LECTURA")))
                    .andExpect(content().string(not(containsString("btn-edit-producto"))));
            mockMvc.perform(get("/inicio"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("id=\"homeProductsTitle\"")))
                    .andExpect(content().string(containsString("home-product-actions")));
            mockMvc.perform(get("/img/productos/{archivo}", "Muñequera.webp"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/webp"));
            mockMvc.perform(get("/img/productos/{archivo}", "Barra de Vainilla.webp"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/webp"));
            mockMvc.perform(get("/img/{archivo}", "Guantes de Entrenamiento.jpeg"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/webp"));
            mockMvc.perform(get("/img/login-bg.jpg"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/jpeg"));
        } finally {
            productoRepository.deleteAll(productos);
        }
    }

    @BeforeEach
    void cleanDb() {
        congelamientoRepository.deleteAll();
        pagoRepository.deleteAll();
        membresiaRepository.deleteAll();
        socioRepository.deleteAll();
        usuarioRepository.deleteAll();
        planRepository.deleteAll();
        afluenciaRepository.deleteAll();
    }

    private MockHttpSession sessionWithRole(String username, String role) {
        if (usuarioRepository.findByUsername(username).isEmpty()) {
            Usuario usuario = new Usuario();
            usuario.setUsername(username);
            usuario.setPassword("fixture");
            usuario.setRol(Rol.valueOf(role));
            usuarioRepository.save(usuario);
        }
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                username,
                "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_" + role))
        );
        SecurityContext context = new SecurityContextImpl(auth);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        return session;
    }

    @Test
    @DisplayName("D7 - Navbar público muestra accesos distintos por cada uno de los 4 roles sin menú de acceso total")
    void testNavbarCuatroRolesDiferenciados() throws Exception {
        // Cliente
        mockMvc.perform(get("/inicio").session(sessionWithRole("cli@energygym.pe", "CLIENTE")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("MI PORTAL")))
                .andExpect(content().string(not(containsString("PANEL ADMIN"))))
                .andExpect(content().string(not(containsString("GESTOR TÉCNICO"))));

        // Recepción
        mockMvc.perform(get("/inicio").session(sessionWithRole("rec@energygym.pe", "RECEPCION")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("RECEPCIÓN")))
                .andExpect(content().string(not(containsString("PANEL ADMIN"))))
                .andExpect(content().string(not(containsString("MI PORTAL"))))
                .andExpect(content().string(not(containsString("GESTOR TÉCNICO"))));

        // Administración
        mockMvc.perform(get("/inicio").session(sessionWithRole("adm@energygym.pe", "ADMINISTRACION")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PANEL ADMIN")))
                .andExpect(content().string(not(containsString("MI PORTAL"))))
                .andExpect(content().string(not(containsString("GESTOR TÉCNICO"))));

        // Gestor Técnico
        mockMvc.perform(get("/inicio").session(sessionWithRole("tec@energygym.pe", "GESTOR_TECNICO")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("GESTOR TÉCNICO")))
                .andExpect(content().string(containsString("/tecnico/cuentas")))
                .andExpect(content().string(not(containsString("PANEL ADMIN"))))
                .andExpect(content().string(not(containsString("MI PORTAL"))));
    }

    @Test
    @DisplayName("D4 / M07 - Dashboard sin pagos muestra 0.00 y nunca 16,450.00 prefijado; sin enlace VISTA CLIENTE")
    void testDashboardSinPagosMuestraCeroYSinMenuUniversal() throws Exception {
        mockMvc.perform(get("/admin/dashboard").session(sessionWithRole("admin@energygym.pe", "ADMINISTRACION")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("0.00")))
                .andExpect(content().string(containsString("SIN PAGOS")))
                .andExpect(content().string(containsString("Afluencia por día de la semana")))
                .andExpect(content().string(containsString("LUN: 0")))
                .andExpect(content().string(not(containsString("Sin registros de afluencia en este período"))))
                .andExpect(content().string(not(containsString("16,450"))))
                .andExpect(content().string(not(containsString("VISTA CLIENTE"))));
    }

    @Test
    void dashboardRendersTheChosenDayAndTheCurrentSnapshot() throws Exception {
        RegistroAfluencia registro = new RegistroAfluencia();
        registro.setFecha(LocalDate.of(2026, 1, 5));
        registro.setFranjaHoraria(FranjaHoraria.TARDE_NOCHE);
        registro.setConcurrenciaAprox(17);
        afluenciaRepository.save(registro);

        mockMvc.perform(get("/admin/dashboard").param("desde", "2026-01-05")
                        .session(sessionWithRole("admin@example.test", "ADMINISTRACION")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("05/01/2026")))
                .andExpect(content().string(containsString("Ingresos del período")))
                .andExpect(content().string(containsString("Pico en una franja")))
                .andExpect(content().string(containsString("17 personas")))
                .andExpect(content().string(containsString("Estado actual")))
                .andExpect(content().string(containsString("Evolución de ingresos")))
                .andExpect(content().string(containsString("Volumen de pagos")))
                .andExpect(content().string(containsString("Exportar a Excel")));
    }

    @Test
    void dashboardExportsTheSelectedPeriodAsAnExcelWorkbook() throws Exception {
        byte[] content = mockMvc.perform(get("/admin/dashboard").param("desde", "2026-01-05").param("formato", "xlsx")
                        .session(sessionWithRole("admin@example.test", "ADMINISTRACION")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=dashboard-2026-01-05-a-2026-01-05.xlsx"))
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn().getResponse().getContentAsByteArray();
        var files = new java.util.HashMap<String, String>();
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(content))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(files.get("xl/workbook.xml").contains("Estado actual"));
        org.junit.jupiter.api.Assertions.assertTrue(files.get("xl/worksheets/sheet1.xml").contains("05/01/2026"));
        org.junit.jupiter.api.Assertions.assertTrue(files.get("xl/worksheets/sheet1.xml").contains("<v>0.00</v>"));
        org.junit.jupiter.api.Assertions.assertTrue(files.get("xl/worksheets/sheet2.xml").contains("2026-01-05"));
    }

    @Test
    void dashboardRendersAnInvalidRangeWithoutMisleadingMetrics() throws Exception {
        mockMvc.perform(get("/admin/dashboard").param("desde", "2026-01-06").param("hasta", "2026-01-05")
                        .session(sessionWithRole("admin@example.test", "ADMINISTRACION")))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("La fecha hasta no puede ser anterior")))
                .andExpect(content().string(not(containsString("Ingresos del período"))));
    }

    @Test
    @DisplayName("D1 / C04 + D3 - Nombre de socio con payload HTML se renderiza escapado como texto y usa btn-edit-socio")
    void testSociosEscapaPayloadHtmlYUsaContratoRest() throws Exception {
        Usuario u = new Usuario();
        u.setUsername("xss@energygym.pe");
        u.setPassword("encoded");
        u.setRol(Rol.CLIENTE);
        u.setActivo(true);

        Socio s = new Socio();
        s.setDni("70123456");
        s.setNombres("<img src=x onerror=alert(1)>");
        s.setApellidos("Prueba XSS");
        s.setTelefono("987654321");
        s.setUsuario(u);
        socioRepository.save(s);

        mockMvc.perform(get("/admin/socios").session(sessionWithRole("rec@energygym.pe", "RECEPCION")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;img src=x onerror=alert(1)&gt;")))
                .andExpect(content().string(not(containsString("<img src=x onerror=alert(1)>"))))
                .andExpect(content().string(containsString("btn-edit-socio")))
                .andExpect(content().string(not(containsString("btn-edit-row"))));
    }

    @Test
    @DisplayName("D5 / M08 + D6 - Enlaces sociales reales, codificación UTF-8 limpia y afluencia con estado real sin registros")
    void testPublicVistasUtf8EnlacesRealesYAfluenciaReal() throws Exception {
        mockMvc.perform(get("/afluencia"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SIN REGISTROS")))
                .andExpect(content().string(not(containsString("https://wa.me/51987654321"))))
                .andExpect(content().string(not(containsString("javascript:void(0)"))))
                .andExpect(content().string(not(containsString("\ufffd"))));

        mockMvc.perform(get("/planes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Las Américas")))
                .andExpect(content().string(containsString("Documento interno sin validez tributaria".toLowerCase())))
                .andExpect(content().string(not(containsString("\ufffd"))));
    }

    @Test
    @DisplayName("D5 / M08 - Endpoint /cliente/api/congelamiento persiste y lista solicitudes del socio autenticado")
    void testCongelamientoApiPersistente() throws Exception {
        Usuario u = new Usuario();
        u.setUsername("socio.freeze@energygym.pe");
        u.setPassword("encoded");
        u.setRol(Rol.CLIENTE);
        u.setActivo(true);

        Socio s = new Socio();
        s.setDni("71234567");
        s.setNombres("Lucia");
        s.setApellidos("Ramos");
        s.setUsuario(u);
        socioRepository.save(s);

        Plan plan = new Plan();
        plan.setNombre("Plan Plus");
        plan.setPrecio(119.0);
        plan.setDuracionDias(30);
        plan.setActivo(true);
        plan = planRepository.save(plan);

        Membresia m = new Membresia();
        m.setSocio(s);
        m.setPlan(plan);
        m.setFechaInicio(LocalDate.now().minusDays(2));
        m.setFechaFin(LocalDate.now().plusDays(28));
        m.setEstado(EstadoMembresia.ACTIVA);
        membresiaRepository.save(m);

        MockHttpSession clienteSession = sessionWithRole("socio.freeze@energygym.pe", "CLIENTE");
        String payload = String.format(
                "{\"dias\":7,\"fechaInicioSolicitada\":\"%s\",\"motivo\":\"Viaje de estudios programado\"}",
                LocalDate.now().plusDays(1)
        );

        mockMvc.perform(post("/cliente/api/congelamiento")
                        .session(clienteSession)
                        .with(csrf())
                        .contentType("application/json")
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.solicitud.dias").value(7))
                .andExpect(jsonPath("$.solicitud.estado").value("PENDIENTE"));

        mockMvc.perform(get("/cliente/api/congelamiento").session(clienteSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solicitudes.length()").value(1))
                .andExpect(jsonPath("$.solicitudes[0].motivo").value("Viaje de estudios programado"));
    }
}
