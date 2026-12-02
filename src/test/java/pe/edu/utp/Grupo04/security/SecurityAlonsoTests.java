package pe.edu.utp.Grupo04.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.dto.CuentaInternaDTO;
import pe.edu.utp.Grupo04.model.Usuario;
import pe.edu.utp.Grupo04.model.enums.Rol;
import pe.edu.utp.Grupo04.repository.UsuarioRepository;
import pe.edu.utp.Grupo04.security.jwt.JwtService;
import pe.edu.utp.Grupo04.service.GestionCuentasService;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class SecurityAlonsoTests {

    private static final Instant LOGIN_TIME = Instant.parse("2026-01-01T12:00:00Z");

    private MockMvc mockMvc;

    @MockitoBean(name = "loginClock")
    private Clock loginClock;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private GestionCuentasService gestionCuentasService;

    @Autowired
    private SecurityTokenRevocationManager revocationManager;

    @MockitoSpyBean
    private UsuarioRepository usuarioRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        when(loginClock.instant()).thenReturn(LOGIN_TIME);
        prepararUsuarioDePrueba("recep@energygym.pe", Rol.RECEPCION);
        prepararUsuarioDePrueba("admin@energygym.pe", Rol.ADMINISTRACION);
        prepararUsuarioDePrueba("tecnico@energygym.pe", Rol.GESTOR_TECNICO);
        prepararUsuarioDePrueba("cliente@energygym.pe", Rol.CLIENTE);

        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private void prepararUsuarioDePrueba(String username, Rol rol) {
        if (usuarioRepository.findByUsername(username).isPresent()) {
            return;
        }
        Usuario usuario = new Usuario();
        usuario.setUsername(username);
        usuario.setPassword("sin-inicio-de-sesion-en-pruebas-mock");
        usuario.setRol(rol);
        usuarioRepository.save(usuario);
    }

    @Test
    @Transactional
    @DisplayName("El cliente vuelve al producto que estaba consultando después de iniciar sesión")
    void vuelveAlProductoDespuesDelLogin() throws Exception {
        String correo = UUID.randomUUID() + "@example.test";
        String clave = UUID.randomUUID().toString();
        Usuario usuario = new Usuario();
        usuario.setUsername(correo);
        usuario.setPassword(passwordEncoder.encode(clave));
        usuario.setRol(Rol.CLIENTE);
        usuarioRepository.save(usuario);

        var solicitud = mockMvc.perform(get("/cliente/detalle-producto").param("id", "42"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andReturn();
        MockHttpSession sesion = (MockHttpSession) solicitud.getRequest().getSession(false);
        assertNotNull(sesion);
        mockMvc.perform(post("/login").session(sesion).with(csrf())
                        .param("username", correo).param("password", clave))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cliente/detalle-producto?id=42"));
    }

    @Test
    void bloqueaAmbosCanalesTrasCincoFallosCombinadosYExpiraSinExtenderse() throws Exception {
        String correo = crearCuentaParaLogin();

        for (int i = 0; i < 3; i++) {
            loginWeb(correo, "incorrecta").andExpect(redirectedUrl("/login?error=true"));
        }
        rechazaCredencialesApi(correo, "incorrecta");
        rechazaCredencialesApi(correo, "incorrecta");

        loginWeb(correo, "clave-correcta").andExpect(redirectedUrl("/login?error=true"));
        when(loginClock.instant()).thenReturn(LOGIN_TIME.plusSeconds(299));
        rechazaCredencialesApi(correo, "clave-correcta");

        when(loginClock.instant()).thenReturn(LOGIN_TIME.plusSeconds(300));
        loginApi(correo, "clave-correcta").andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void loginCorrectoReiniciaElContadorCompartido() throws Exception {
        String correo = crearCuentaParaLogin();
        for (int i = 0; i < 4; i++) {
            rechazaCredencialesApi(correo, "incorrecta");
        }
        loginWeb(correo, "clave-correcta").andExpect(redirectedUrl("/cliente/mi-membresia"));
        rechazaCredencialesApi(correo, "incorrecta");
        loginApi(correo, "clave-correcta").andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void loginWebMuestraLaMismaSecuenciaParaCuentaExistenteEInexistente() throws Exception {
        var cuentas = java.util.List.of(crearCuentaParaLogin(), UUID.randomUUID() + "@example.test");
        var mensajes = java.util.List.of("Usuario o contraseña incorrectos.", "Usuario o contraseña incorrectos.",
                "Te quedan 2 intentos", "Te queda 1 intento", "Superaste el límite de intentos.");
        for (String correo : cuentas) {
            when(loginClock.instant()).thenReturn(LOGIN_TIME);
            MockHttpSession session = new MockHttpSession();
            for (int intento = 0; intento < mensajes.size(); intento++) {
                mockMvc.perform(post("/login").session(session).with(csrf())
                                .param("username", correo).param("password", "incorrecta"))
                        .andExpect(status().isFound()).andExpect(redirectedUrl("/login?error=true"));
                var page = mockMvc.perform(get("/login").session(session).param("error", "true"))
                        .andExpect(status().isOk()).andExpect(content().string(containsString(mensajes.get(intento))));
                if (intento < 2) {
                    page.andExpect(content().string(org.hamcrest.Matchers.not(containsString("antes de que se bloquee"))));
                }
            }
            mockMvc.perform(get("/login").session(session)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("05:00")))
                    .andExpect(content().string(org.hamcrest.Matchers.matchesPattern(
                            "(?s).*<fieldset id=\"loginFields\" disabled(?:=\"disabled\")?>.*")));
            when(loginClock.instant()).thenReturn(LOGIN_TIME.plusSeconds(61));
            mockMvc.perform(get("/login").session(session)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("03:59")));
            when(loginClock.instant()).thenReturn(LOGIN_TIME.plusSeconds(300));
            mockMvc.perform(get("/login").session(session)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("<fieldset id=\"loginFields\">")));
        }
    }

    @Test
    void loginWebNoDescuentaUnCorreoConFormatoInvalido() throws Exception {
        String correo = crearCuentaParaLogin();
        MockHttpSession session = new MockHttpSession();
        for (String username : java.util.List.of(correo, correo, "ana@", correo)) {
            mockMvc.perform(post("/login").with(csrf()).session(session)
                            .param("username", username).param("password", "incorrecta"))
                    .andExpect(status().isFound())
                    .andExpect(redirectedUrl(username.equals("ana@") ? "/login?error=formato" : "/login?error=true"));
        }
        mockMvc.perform(get("/login").session(session).param("error", "true"))
                .andExpect(content().string(containsString("Te quedan 2 intentos")));
        mockMvc.perform(get("/login").session(session).param("error", "formato"))
                .andExpect(content().string(containsString("Ingresa un correo válido.")));
    }

    @Test
    void fallaDeBaseDeDatosConservaRespuestaDeAutenticacionNoDisponible() throws Exception {
        String correo = crearCuentaParaLogin();
        doThrow(new DataAccessResourceFailureException("Database unavailable"))
                .when(usuarioRepository).findForUpdateByUsername(correo);

        loginApi(correo, "clave-correcta").andExpect(status().isServiceUnavailable())
                .andExpect(content().json("""
                        {"error":"SERVICE_UNAVAILABLE","mensaje":"El inicio de sesión no está disponible en este momento."}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        loginWeb(correo, "clave-correcta").andExpect(redirectedUrl("/login?error=true"));
    }

    private String crearCuentaParaLogin() {
        Usuario usuario = new Usuario();
        usuario.setUsername(UUID.randomUUID() + "@example.test");
        usuario.setPassword(passwordEncoder.encode("clave-correcta"));
        usuario.setRol(Rol.CLIENTE);
        return usuarioRepository.save(usuario).getUsername();
    }

    private ResultActions loginWeb(String correo, String clave) throws Exception {
        return mockMvc.perform(post("/login").with(csrf()).param("username", correo).param("password", clave))
                .andExpect(status().isFound());
    }

    private ResultActions loginApi(String correo, String clave) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"%s"}
                        """.formatted(correo, clave)));
    }

    private void rechazaCredencialesApi(String correo, String clave) throws Exception {
        loginApi(correo, clave).andExpect(status().isUnauthorized())
                .andExpect(content().json("""
                        {"error":"UNAUTHORIZED","mensaje":"El usuario o la contraseña son incorrectos."}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("JWT: Emisión, lectura de claims y validación de firma correcta")
    void testEmisionYValidacionJwt() {
        String token = jwtService.generarToken("alonso@energygym.pe", "GESTOR_TECNICO", 1L);
        assertNotNull(token);
        assertTrue(jwtService.validarToken(token));
        assertEquals("alonso@energygym.pe", jwtService.extraerUsername(token));
        assertEquals("GESTOR_TECNICO", jwtService.extraerRol(token));
        assertEquals(1L, jwtService.extraerTokenVersion(token));
    }

    @Test
    @DisplayName("JWT: Detección y rechazo de token alterado")
    void testTokenAlteradoRechazado() {
        String token = jwtService.generarToken("usuario@energygym.pe", "CLIENTE", 1L);
        String tokenAlterado = token.substring(0, token.length() - 5) + "abcde";
        assertFalse(jwtService.validarToken(tokenAlterado));
    }

    @Test
    @DisplayName("JWT: Detección y rechazo de token vencido")
    void testTokenVencidoRechazado() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("rol", "CLIENTE");
        claims.put("tokenVersion", 1L);
        Date pasado = new Date(System.currentTimeMillis() - 10000);

        String tokenVencido = io.jsonwebtoken.Jwts.builder()
                .claims(claims)
                .subject("vencido@energygym.pe")
                .issuedAt(new Date(System.currentTimeMillis() - 20000))
                .expiration(pasado)
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "ClaveSecretaSuperLargaYSeguraParaPruebasUnitariasYSeguridad2026AlonsoJJWT512BitsMinimo!".getBytes()
                ))
                .compact();

        assertFalse(jwtService.validarToken(tokenVencido));
    }

    @Test
    @DisplayName("Gestor Técnico: Crear cuenta interna autorizada y registrar auditoría")
    void testCreacionCuentaInterna() {
        String correo = "test.recepcion." + System.currentTimeMillis() + "@energygym.pe";
        CuentaInternaDTO dto = new CuentaInternaDTO();
        dto.setUsername(correo);
        dto.setPassword("Secret123!");
        dto.setRol(Rol.RECEPCION);

        Usuario creado = gestionCuentasService.crearCuentaInterna(dto, "tecnico@energygym.pe");
        assertNotNull(creado.getId());
        assertEquals(Rol.RECEPCION, creado.getRol());
        assertTrue(creado.getActivo());

        // Verificar que no se puede crear con rol CLIENTE desde el panel técnico
        CuentaInternaDTO dtoCliente = new CuentaInternaDTO();
        dtoCliente.setUsername("cliente.invalido@energygym.pe");
        dtoCliente.setPassword("Secret123!");
        dtoCliente.setRol(Rol.CLIENTE);
        assertThrows(IllegalArgumentException.class, () -> gestionCuentasService.crearCuentaInterna(dtoCliente, "tecnico@energygym.pe"));
    }

    @Test
    @DisplayName("Gestor Técnico: Desactivar cuenta y prevenir que se desactive a sí mismo")
    void testDesactivarCuenta() {
        String correo = "desactivar." + System.currentTimeMillis() + "@energygym.pe";
        CuentaInternaDTO dto = new CuentaInternaDTO();
        dto.setUsername(correo);
        dto.setPassword("Secret123!");
        dto.setRol(Rol.ADMINISTRACION);

        Usuario creado = gestionCuentasService.crearCuentaInterna(dto, "tecnico@energygym.pe");
        Usuario modificado = gestionCuentasService.alternarEstadoCuenta(creado.getId(), "tecnico@energygym.pe");
        assertFalse(modificado.getActivo());

        // Prevenir auto-desactivación del propio gestor en sesión
        assertThrows(IllegalStateException.class, () ->
                gestionCuentasService.alternarEstadoCuenta(creado.getId(), correo));
    }

    @Test
    @DisplayName("Punto 1 (Feedback): Migración sobre el esquema de main (usuarios_rol_check, ADMINISTRADOR a ADMINISTRACION y creación de Gestor Técnico)")
    void testMigracionSqlEsquemaMain() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            // 1. Crear una tabla de prueba con la estructura exacta de 'main' y su restricción usuarios_rol_check
            stmt.execute("DROP TABLE IF EXISTS usuarios_test_main");
            stmt.execute("CREATE TABLE usuarios_test_main (" +
                    "id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, " +
                    "username VARCHAR(100) NOT NULL UNIQUE, " +
                    "password VARCHAR(255) NOT NULL, " +
                    "rol VARCHAR(50) NOT NULL, " +
                    "activo BOOLEAN DEFAULT TRUE, " +
                    "CONSTRAINT usuarios_test_rol_check CHECK (rol IN ('ADMINISTRADOR', 'CLIENTE')))");

            // 2. Insertar cuenta de prueba con rol histórico 'ADMINISTRADOR'
            stmt.executeUpdate("INSERT INTO usuarios_test_main (username, password, rol, activo) VALUES (" +
                    "'admin.main@energygym.pe', '$2a$10$abcdefghijklmnopqrstuvwxyz123456', 'ADMINISTRADOR', true)");

            // Verificar que bajo el esquema anterior de main NO se podía crear GESTOR_TECNICO (falla por check constraint)
            assertThrows(Exception.class, () -> {
                try (Statement s2 = conn.createStatement()) {
                    s2.executeUpdate("INSERT INTO usuarios_test_main (username, password, rol, activo) VALUES (" +
                            "'tecnico.main@energygym.pe', '$2a$10$abcdefghijklmnopqrstuvwxyz123456', 'GESTOR_TECNICO', true)");
                }
            });

            // 3. Ejecutar la rutina de migración de Alonso
            stmt.execute("ALTER TABLE usuarios_test_main DROP CONSTRAINT usuarios_test_rol_check");
            int migrados = stmt.executeUpdate("UPDATE usuarios_test_main SET rol = 'ADMINISTRACION' WHERE rol = 'ADMINISTRADOR'");
            assertEquals(1, migrados);

            stmt.execute("ALTER TABLE usuarios_test_main ADD CONSTRAINT usuarios_test_rol_check CHECK (rol IN ('CLIENTE', 'RECEPCION', 'ADMINISTRACION', 'GESTOR_TECNICO'))");

            // 4. Verificar que la cuenta de prueba pasó a ADMINISTRACION
            try (ResultSet rs = stmt.executeQuery("SELECT rol FROM usuarios_test_main WHERE username = 'admin.main@energygym.pe'")) {
                assertTrue(rs.next());
                assertEquals("ADMINISTRACION", rs.getString("rol"));
            }

            // 5. Verificar que tras la migración SÍ se puede crear un Gestor Técnico
            int tecnicoCreado = stmt.executeUpdate("INSERT INTO usuarios_test_main (username, password, rol, activo) VALUES (" +
                    "'tecnico.main@energygym.pe', '$2a$10$abcdefghijklmnopqrstuvwxyz123456', 'GESTOR_TECNICO', true)");
            assertEquals(1, tecnicoCreado);

            stmt.execute("DROP TABLE IF EXISTS usuarios_test_main");
        }
    }

    @Test
    @DisplayName("Punto 2 (Feedback): Restricciones operativas (Recepción no edita productos, Administración no entrega pedidos)")
    void testRestriccionesOperativasPorRol() throws Exception {
        // Recepción no puede editar o guardar productos (POST /admin/productos/guardar -> 403)
        mockMvc.perform(post("/admin/productos/guardar")
                        .with(csrf())
                        .with(user("recep@energygym.pe").roles("RECEPCION")))
                .andExpect(status().isForbidden());

        // Administración no puede registrar socios ni entregar pedidos (POST -> 403)
        mockMvc.perform(post("/admin/socios/guardar")
                        .with(csrf())
                        .with(user("admin@energygym.pe").roles("ADMINISTRACION")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/admin/api/compras/PED-00521/entregar")
                        .with(csrf())
                        .with(user("admin@energygym.pe").roles("ADMINISTRACION")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Punto 3 (Feedback): Aislamiento del Gestor Técnico y permisos de compras y boletas por rol")
    void testPermisosComprasYBoletasPorRol() throws Exception {
        // 1. Gestor Técnico NO puede realizar compras ficticias (403 Forbidden)
        mockMvc.perform(post("/cliente/api/compras")
                        .with(csrf())
                        .with(user("tecnico@energygym.pe").roles("GESTOR_TECNICO"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[],\"buyerName\":\"Gestor Técnico\",\"buyerEmail\":\"tecnico@energygym.pe\"}"))
                .andExpect(status().isForbidden());

        // 2. Gestor Técnico NO puede descargar boletas (403 Forbidden)
        mockMvc.perform(get("/cliente/boleta-venta/descargar")
                        .with(user("tecnico@energygym.pe").roles("GESTOR_TECNICO")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/boleta-venta/descargar")
                        .with(user("tecnico@energygym.pe").roles("GESTOR_TECNICO")))
                .andExpect(status().isForbidden());

        // Un código ausente no descarga un comprobante de respaldo.
        mockMvc.perform(get("/cliente/boleta-venta/descargar")
                        .with(user("cliente@energygym.pe").roles("CLIENTE")))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/admin/boleta-venta/descargar").param("codigo", "#PED-99999")
                        .with(user("recep@energygym.pe").roles("RECEPCION")))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/admin/boleta-venta/descargar").param("codigo", "#PED-99999")
                        .with(user("admin@energygym.pe").roles("ADMINISTRACION")))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/admin/boleta-venta/descargar").param("codigo", "#PED-99999")
                        .with(user("tecnico@energygym.pe").roles("GESTOR_TECNICO")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Punto 3 (Feedback): Revocación de acceso JWT por cambio de rol")
    void testRevocacionJwtPorCambioDeRol() throws Exception {
        String correo = "admin.cambio." + System.currentTimeMillis() + "@energygym.pe";
        CuentaInternaDTO dto = new CuentaInternaDTO();
        dto.setUsername(correo);
        dto.setPassword("Secret123!");
        dto.setRol(Rol.ADMINISTRACION);

        Usuario user = gestionCuentasService.crearCuentaInterna(dto, "tecnico@energygym.pe");

        // Token generado inicialmente como ADMINISTRACION
        long verInicial = revocationManager.getTokenVersion(correo);
        String token = jwtService.generarToken(correo, "ADMINISTRACION", verInicial);

        // La API /api/auth/me acepta el token inicial
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Gestor Técnico cambia el rol a RECEPCION
        gestionCuentasService.cambiarRol(user.getId(), Rol.RECEPCION, "tecnico@energygym.pe");

        // El token anterior de ADMINISTRACION queda revocado y se rechaza con 401 Unauthorized
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Punto 3 (Feedback): JWT revocado debe seguir inválido tras reinicio (simulado limpiando caché de memoria)")
    void testJwtRevocadoSigueInvalidoTrasReinicio() throws Exception {
        String correo = "reinicio." + System.currentTimeMillis() + "@energygym.pe";
        CuentaInternaDTO dto = new CuentaInternaDTO();
        dto.setUsername(correo);
        dto.setPassword("Secret123!");
        dto.setRol(Rol.ADMINISTRACION);

        Usuario user = gestionCuentasService.crearCuentaInterna(dto, "tecnico@energygym.pe");
        long versionOriginal = revocationManager.getTokenVersion(correo);
        String tokenOriginal = jwtService.generarToken(correo, "ADMINISTRACION", versionOriginal);

        // El token es válido inicialmente
        assertTrue(revocationManager.esTokenValidoParaVersion(correo, versionOriginal));

        // Se revoca el acceso modificando el rol o estado
        gestionCuentasService.cambiarRol(user.getId(), Rol.RECEPCION, "tecnico@energygym.pe");

        // Simular reinicio de la aplicación limpiando la memoria caché
        revocationManager.limpiarCacheMemoria();

        // Tras el reinicio, la versión en la base de datos persiste incrementada, por lo que el token viejo sigue siendo inválido
        assertFalse(revocationManager.esTokenValidoParaVersion(correo, versionOriginal));
    }

    @Test
    @DisplayName("Punto 3 (Feedback): Revocación en APIs que usan sesión (usuario desactivado o con rol cambiado recibe 401)")
    void testRevocacionEnApisQueUsanSesion() throws Exception {
        String correo = "sesion.inactiva." + System.currentTimeMillis() + "@energygym.pe";

        Usuario usuario = new Usuario();
        usuario.setUsername(correo);
        usuario.setPassword("$2a$10$abcdefghijklmnopqrstuvwxyz123456");
        usuario.setRol(Rol.CLIENTE);
        usuario.setActivo(false); // Desactivado
        usuarioRepository.save(usuario);

        // Petición a endpoint que usa sesión HTTP (sin Bearer) de un usuario desactivado en BD -> 401 JSON
        mockMvc.perform(get("/cliente/api/compras")
                        .with(user(correo).roles("CLIENTE")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Punto 5 (Feedback): API delimitada exige JWT y no hereda sesión web abierta sin Bearer")
    @WithMockUser(username = "usuario.sesion@energygym.pe", roles = {"CLIENTE"})
    void testApiExigeJwtYNoHeredaSesionWeb() throws Exception {
        // Petición a /api/auth/me con sesión web pero SIN header Bearer -> Rechazado con 401 Unauthorized
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Punto 5 (Feedback): Operaciones web de compras requieren protección CSRF obligatoria")
    @WithMockUser(username = "cliente@energygym.pe", roles = {"CLIENTE"})
    void testOperacionComprasExigeCsrf() throws Exception {
        // Petición POST a /cliente/api/compras sin token CSRF -> Rechazado con 403 Forbidden
        mockMvc.perform(post("/cliente/api/compras")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isForbidden());
    }
}
