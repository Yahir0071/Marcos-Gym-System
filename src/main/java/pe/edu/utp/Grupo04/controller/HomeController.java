package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.utp.Grupo04.dto.CompraItemDTO;
import pe.edu.utp.Grupo04.dto.CompraRequestDTO;
import pe.edu.utp.Grupo04.exception.ValidacionNegocioException;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.model.Promocion;
import pe.edu.utp.Grupo04.model.Reclamacion;
import pe.edu.utp.Grupo04.model.Socio;
import pe.edu.utp.Grupo04.repository.ReclamacionRepository;
import pe.edu.utp.Grupo04.service.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Controlador para las vistas públicas, inicio, login y flujo completo de contratación de membresías.
 * Cumple con Clean Code y los principios SOLID.
 */
@Slf4j
@Controller
public class HomeController {

    private final PlanService planService;
    private final PromocionService promocionService;
    private final ProductoService productoService;
    private final SocioService socioService;
    private final MembresiaService membresiaService;
    private final OrdenCompraService ordenCompraService;
    private final TransactionTemplate transacciones;
    private final RegistrationEmailVerification emailVerification;
    private final RegistroEmailNotificacionService registroEmailNotificacionService;
    private final ReclamacionRepository reclamacionRepository;

    public HomeController(PlanService planService,
                          PromocionService promocionService,
                          ProductoService productoService,
                          SocioService socioService,
                          MembresiaService membresiaService,
                          OrdenCompraService ordenCompraService,
                          TransactionTemplate transacciones,
                          RegistrationEmailVerification emailVerification,
                          RegistroEmailNotificacionService registroEmailNotificacionService,
                          ReclamacionRepository reclamacionRepository) {
        this.planService = planService;
        this.promocionService = promocionService;
        this.productoService = productoService;
        this.socioService = socioService;
        this.membresiaService = membresiaService;
        this.ordenCompraService = ordenCompraService;
        this.transacciones = transacciones;
        this.emailVerification = emailVerification;
        this.registroEmailNotificacionService = registroEmailNotificacionService;
        this.reclamacionRepository = reclamacionRepository;
    }

    @GetMapping({"/", "/inicio"})
    public String inicio(Model model) {
        model.addAttribute("planes", planService.listarActivos());
        model.addAttribute("promociones", promocionService.listarVigentes());
        model.addAttribute("productos", productoService.listarCatalogoActivo());
        return "public/inicio";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/libro-reclamaciones")
    public String libroReclamaciones() {
        return "public/libro-reclamaciones";
    }

    @PostMapping("/libro-reclamaciones")
    public String registrarReclamacion(@RequestParam(defaultValue = "") String tipo,
                                       @RequestParam(defaultValue = "") String bien,
                                       @RequestParam(defaultValue = "") String nombres,
                                       @RequestParam(defaultValue = "") String documento,
                                       @RequestParam(defaultValue = "") String email,
                                       @RequestParam(defaultValue = "") String telefono,
                                       @RequestParam(defaultValue = "") String detalle,
                                       @RequestParam(defaultValue = "") String pedido,
                                       Model model) {
        String tipoNorm = "QUEJA".equalsIgnoreCase(tipo.trim()) ? "QUEJA" : "RECLAMO";
        String bienNorm = "PRODUCTO".equalsIgnoreCase(bien.trim()) ? "PRODUCTO" : "SERVICIO";
        String nombresLimpio = nombres.trim();
        String docLimpio = documento.trim();
        String emailLimpio = email.trim();
        String telLimpio = telefono.trim();
        String detalleLimpio = detalle.trim();
        String pedidoLimpio = pedido.trim();

        if (nombresLimpio.length() < 3 || docLimpio.length() < 8
                || !RegistrationEmailVerification.validAddress(emailLimpio)
                || detalleLimpio.length() < 15) {
            model.addAttribute("errorReclamo", "Revisa los campos obligatorios: nombre completo, documento (mín. 8 dígitos), correo válido y detalle (mín. 15 caracteres).");
            model.addAttribute("valTipo", tipoNorm);
            model.addAttribute("valBien", bienNorm);
            model.addAttribute("valNombres", nombresLimpio);
            model.addAttribute("valDocumento", docLimpio);
            model.addAttribute("valEmail", emailLimpio);
            model.addAttribute("valTelefono", telLimpio);
            model.addAttribute("valDetalle", detalleLimpio);
            model.addAttribute("valPedido", pedidoLimpio);
            return "public/libro-reclamaciones";
        }

        java.time.ZonedDateTime ahora = java.time.ZonedDateTime.now(TarifaInscripcion.ZONA_LIMA);
        Reclamacion reclamacion = new Reclamacion();
        reclamacion.setTipo(tipoNorm);
        reclamacion.setBien(bienNorm);
        reclamacion.setNombres(nombresLimpio);
        reclamacion.setDocumento(docLimpio);
        reclamacion.setEmail(emailLimpio.toLowerCase(Locale.ROOT));
        reclamacion.setTelefono(telLimpio.isEmpty() ? null : telLimpio);
        reclamacion.setDetalle(detalleLimpio);
        reclamacion.setPedido(pedidoLimpio.isEmpty() ? "Atención y respuesta conforme a ley." : pedidoLimpio);
        reclamacion.setEstado("PENDIENTE");
        reclamacion.setFechaRegistro(ahora.toLocalDateTime());
        Reclamacion guardada = reclamacionRepository.save(reclamacion);
        String codigo = String.format("LR-%d-%05d", ahora.getYear(), guardada.getId());
        guardada.setCodigo(codigo);
        reclamacionRepository.save(guardada);

        String fechaHora = ahora.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));

        model.addAttribute("constanciaRegistrada", true);
        model.addAttribute("codigoReclamo", codigo);
        model.addAttribute("fechaReclamo", fechaHora);
        model.addAttribute("tipoReclamo", tipoNorm);
        model.addAttribute("bienReclamo", bienNorm);
        model.addAttribute("nombresReclamo", nombresLimpio);
        model.addAttribute("documentoReclamo", docLimpio);
        model.addAttribute("emailReclamo", emailLimpio);
        model.addAttribute("telefonoReclamo", telLimpio.isEmpty() ? "No indicado" : telLimpio);
        model.addAttribute("detalleReclamo", detalleLimpio);
        model.addAttribute("pedidoReclamo", guardada.getPedido());
        return "public/libro-reclamaciones";
    }

    private static final Set<String> PERIODOS = Set.of("MENSUAL", "TRIMESTRAL", "ANUAL");
    private static final Set<String> GENEROS = Set.of("MASCULINO", "FEMENINO", "OTRO", "PREFIERO_NO_DECIR");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @GetMapping({"/registrarse", "/register"})
    public String vistaRegistro(@RequestParam(required = false) Long planId,
                                @RequestParam(defaultValue = "MENSUAL") String periodo,
                                @RequestParam(required = false) String cupon,
                                Model model) {
        var planes = listarPlanesContratables();
        Plan elegido = planes.stream().filter(p -> p.getId().equals(planId)).findFirst().orElseGet(() ->
                planes.stream().filter(p -> p.getNombre() != null && p.getNombre().toUpperCase(Locale.ROOT).contains("PLUS"))
                        .findFirst().orElseGet(() -> planes.isEmpty() ? null : planes.getFirst()));
        String cuponNorm = texto(cupon).toUpperCase(Locale.ROOT);
        Promocion promoDb = promocionService.buscarVigentePorCodigo(cuponNorm).orElse(null);
        String cuponValido = (promoDb != null || TarifaInscripcion.CUPONES_DEMO.contains(cuponNorm)) ? cuponNorm : "";
        prepararResumen(model, planes, elegido,
                PERIODOS.contains(periodo) ? periodo : "MENSUAL", cuponValido);
        model.addAttribute("metodoPago", "ONLINE");
        model.addAttribute("tipoComprobante", "BOLETA");
        return "register";
    }

    @PostMapping({"/registrarse", "/registro"})
    public String procesarRegistro(@ModelAttribute RegistroForm datos, Model model, RedirectAttributes flash,
                                    HttpServletRequest request) {
        var planes = listarPlanesContratables();
        Plan elegido = planes.stream().filter(p -> p.getId().toString().equals(datos.planId()))
                .findFirst().orElse(null);
        String periodo = texto(datos.periodo());
        String metodo = texto(datos.metodoPago());
        String comprobante = texto(datos.tipoComprobante());
        String cupon = texto(datos.cupon()).toUpperCase(Locale.ROOT);
        Promocion promoDb = promocionService.buscarVigentePorCodigo(cupon).orElse(null);
        boolean cuponValido = cupon.isEmpty() || promoDb != null || TarifaInscripcion.CUPONES_DEMO.contains(cupon);
        boolean planValido = elegido != null && elegido.getPrecio() != null && elegido.getPrecio() >= 1;
        Plan planParaVista = planValido ? elegido : (planes.isEmpty() ? null : planes.getFirst());
        prepararResumen(model, planes, planParaVista,
                PERIODOS.contains(periodo) ? periodo : "MENSUAL", cuponValido ? cupon : "");
        preservarCampos(model, datos, metodo, comprobante);
        model.addAttribute("correoVerificado", emailVerification.verified(request.getSession(false), texto(datos.email())));

        // Fase 1: Selección de Plan + Modalidad (1 / 3 / 12 meses) + Cupón
        if (!planValido || !PERIODOS.contains(periodo)) {
            return volverAlRegistro(model, 1, "Selecciona un plan disponible y una duración válida.");
        }
        if (!cuponValido) {
            return volverAlRegistro(model, 1, "El cupón ingresado no es válido. Corrige el código o continúa sin cupón.");
        }

        // Fase 2: Datos personales + DNI
        String nombres = texto(datos.nombres()), apellidos = texto(datos.apellidos()), dni = texto(datos.dni());
        String telefono = texto(datos.telefono()), genero = texto(datos.genero()), email = texto(datos.email());
        if (!dni.matches("[0-9]{8}")) {
            return volverAlRegistro(model, 2, "El DNI es obligatorio y debe tener exactamente 8 dígitos numéricos.");
        }
        if (nombres.isEmpty() || apellidos.isEmpty() || nombres.length() > 100 || apellidos.length() > 100) {
            return volverAlRegistro(model, 2, "Faltan tus nombres o apellidos completos (obligatorios, hasta 100 caracteres cada uno).");
        }
        if (!telefono.isEmpty() && !telefono.matches("9[0-9]{8}")) {
            return volverAlRegistro(model, 2, "El número de celular debe tener 9 dígitos y comenzar con 9 (ej. 987654321).");
        }
        if (!genero.isEmpty() && !GENEROS.contains(genero)) {
            return volverAlRegistro(model, 2, "Selecciona una opción de género válida.");
        }

        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        LocalDate nacimiento = null;
        if (!texto(datos.fechaNacimiento()).isEmpty()) {
            try {
                nacimiento = LocalDate.parse(datos.fechaNacimiento());
                if (nacimiento.isAfter(hoy) || nacimiento.isBefore(hoy.minusYears(120))) {
                    return volverAlRegistro(model, 2, "Ingresa una fecha de nacimiento válida.");
                }
                if (nacimiento.isAfter(hoy.minusYears(18))) {
                    return volverAlRegistro(model, 2, "Debes ser mayor de edad (mínimo 18 años) para inscribirte.");
                }
            } catch (DateTimeParseException e) {
                return volverAlRegistro(model, 2, "Ingresa una fecha de nacimiento válida.");
            }
        }

        // Fase 3: Creación de cuenta (correo, contraseña y código de verificación)
        String password = datos.password();
        if (!RegistrationEmailVerification.validAddress(email)) {
            return volverAlRegistro(model, 3, "Ingresa un correo válido de hasta 120 caracteres.");
        }
        if (password == null || password.strip().length() < 6 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return volverAlRegistro(model, 3, "Usa una contraseña de al menos 6 caracteres y hasta 72 bytes.");
        }
        if (!password.equals(datos.confirmPassword())) {
            return volverAlRegistro(model, 3, "Confirma la contraseña. Ambos campos deben coincidir.");
        }

        // Fase 4: Método de pago, comprobante (DNI/RUC) y confirmación final
        if (!Set.of("ONLINE", "RECEPCION").contains(metodo)) {
            return volverAlRegistro(model, 4, "Selecciona un método de pago válido.");
        }
        String ruc = texto(datos.rucFactura()), razonSocial = texto(datos.razonSocialFactura());
        if (!Set.of("BOLETA", "FACTURA").contains(comprobante)
                || ("FACTURA".equals(comprobante) && (!ruc.matches("(10|15|16|17|20)[0-9]{9}") || razonSocial.isEmpty() || razonSocial.length() > 120))) {
            return volverAlRegistro(model, 4, "Para constancia con RUC, ingresa un RUC válido de 11 dígitos (comienza con 10 o 20) y la razón social.");
        }
        if (!"true".equals(datos.aceptaTerminos())) {
            return volverAlRegistro(model, 4, "Confirma que aceptas las condiciones para completar la inscripción.");
        }

        if (!emailVerification.claim(request.getSession(false), email)) {
            model.addAttribute("correoVerificado", false);
            return volverAlRegistro(model, 3, "Verifica tu correo antes de completar el registro.");
        }
        model.addAttribute("correoVerificado", false);

        Socio nuevo = new Socio();
        nuevo.setNombres(nombres);
        nuevo.setApellidos(apellidos);
        nuevo.setDni(dni);
        nuevo.setTelefono(telefono.isEmpty() ? null : telefono);
        nuevo.setGenero(genero.isEmpty() ? null : genero);
        nuevo.setFechaNacimiento(nacimiento);
        TarifaInscripcion tarifa = TarifaInscripcion.calcular(elegido, periodo, cupon, promoDb);
        try {
            if ("RECEPCION".equals(metodo)) {
                var reserva = transacciones.execute(status -> {
                    Socio socio = socioService.registrarSocio(nuevo, email, password);
                    return membresiaService.crearPreinscripcion(socio, elegido, tarifa);
                });
                String fechaLimiteTexto = reserva.getPreinscripcionVence().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                registroEmailNotificacionService.enviarConstanciaPreinscripcion(
                        email,
                        nombres + " " + apellidos,
                        dni,
                        elegido,
                        tarifa,
                        reserva.getCodigoPreinscripcion(),
                        fechaLimiteTexto,
                        reserva.getMontoReservado()
                );
                flash.addFlashAttribute("mensajeExito", "Tu preinscripción quedó registrada. La tarifa se conserva por 72 horas y enviamos la constancia a tu correo.");
                flash.addFlashAttribute("codigoInscripcion", reserva.getCodigoPreinscripcion());
                flash.addFlashAttribute("fechaLimite", fechaLimiteTexto);
                flash.addFlashAttribute("montoPagar", reserva.getMontoReservado());
                flash.addFlashAttribute("planNombre", elegido.getNombre());
                return "redirect:/login?preinscrito=true";
            }

            CompraRequestDTO compra = new CompraRequestDTO();
            compra.setTipoConcepto("MEMBRESIA");
            compra.setPlanId(elegido.getId());
            compra.setPeriodo(periodo);
            String clienteComprobante = "FACTURA".equals(comprobante) ? razonSocial : nombres + " " + apellidos;
            String docTipoComprobante = "FACTURA".equals(comprobante) ? "RUC" : "DNI";
            String docNumComprobante = "FACTURA".equals(comprobante) ? ruc : dni;
            compra.setBuyerName(clienteComprobante);
            compra.setBuyerEmail(email);
            compra.setBuyerDocType(docTipoComprobante);
            compra.setBuyerDocNum(docNumComprobante);
            compra.setCardBrand("SIMULADO");
            compra.setEstado("PAGADO");

            CompraItemDTO item = new CompraItemDTO();
            item.setId(elegido.getId());
            item.setName("MEMBRESÍA " + elegido.getNombre() + " (" + periodo + ")");
            item.setCategory("MEMBRESIA");
            item.setPrice(tarifa.total().doubleValue());
            item.setQty(1);
            compra.getItems().add(item);

            Map<String, Object> orden = transacciones.execute(status -> {
                Socio socio = socioService.registrarSocio(nuevo, email, password);
                membresiaService.asignarPlanASocio(socio.getId(), elegido.getId(), hoy, periodo, tarifa.meses());
                return ordenCompraService.registrarCompraDeInscripcion(compra, socio.getUsuario().getUsername(),
                        tarifa.total().doubleValue());
            });
            int diasMensual = elegido.getDuracionDias() != null && elegido.getDuracionDias() > 0 ? elegido.getDuracionDias() : 30;
            registroEmailNotificacionService.enviarComprobanteInscripcion(
                    email,
                    orden,
                    elegido,
                    tarifa,
                    clienteComprobante,
                    docTipoComprobante,
                    docNumComprobante,
                    hoy,
                    tarifa.fechaFin(hoy, diasMensual)
            );
            flash.addFlashAttribute("boleta", orden.get("boleta"));
            flash.addFlashAttribute("planNombre", elegido.getNombre());
            return "redirect:/login?activado=true";
        } catch (ValidacionNegocioException e) {
            return volverAlRegistro(model, 2, e.getMessage());
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            String detalle = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            int pasoDuplicado = (detalle.contains("correo") || detalle.contains("usuario") || detalle.contains("email")) ? 3 : 2;
            return volverAlRegistro(model, pasoDuplicado, "Verifica que el DNI y el correo no estén registrados y que el plan siga disponible.");
        } catch (Exception e) {
            log.error("No se pudo completar la inscripción", e);
            return volverAlRegistro(model, 4, "No se pudo completar la inscripción. Revisa tus datos e inténtalo de nuevo.");
        }
    }

    private java.util.List<Plan> listarPlanesContratables() {
        return planService.listarActivos().stream()
                .filter(p -> p.getId() != null && p.getPrecio() != null && p.getPrecio() >= 1)
                .toList();
    }

    private void prepararResumen(Model model, java.util.List<Plan> planes, Plan plan, String periodo, String cupon) {
        model.addAttribute("planesDisponibles", planes);
        model.addAttribute("selectedPlan", plan);
        model.addAttribute("planId", plan == null ? null : plan.getId());
        model.addAttribute("cupon", cupon);
        model.addAttribute("periodo", periodo);
        model.addAttribute("fechaNacimientoMax", LocalDate.now(TarifaInscripcion.ZONA_LIMA).minusYears(18));
        java.util.Set<String> cuponesValidos = new java.util.LinkedHashSet<>(TarifaInscripcion.CUPONES_DEMO);
        promocionService.listarVigentes().stream()
                .map(Promocion::getCodigo)
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.strip().toUpperCase(Locale.ROOT))
                .forEach(cuponesValidos::add);
        model.addAttribute("cuponesValidos", cuponesValidos);
        if (plan == null || plan.getPrecio() == null || plan.getPrecio() < 1) {
            return;
        }
        Promocion promoDb = promocionService.buscarVigentePorCodigo(cupon).orElse(null);
        TarifaInscripcion tarifa = TarifaInscripcion.calcular(plan, periodo, cupon, promoDb);
        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        int dias = plan.getDuracionDias() != null && plan.getDuracionDias() > 0 ? plan.getDuracionDias() : 30;
        model.addAttribute("meses", tarifa.meses());
        model.addAttribute("baseMensual", plan.getPrecio());
        model.addAttribute("diasPlanMensual", dias);
        model.addAttribute("precioTotal", tarifa.total());
        model.addAttribute("subtotalSinDescuento", tarifa.subtotal());
        model.addAttribute("discPct", tarifa.porcentajePeriodo());
        model.addAttribute("descuentoCupon", tarifa.descuentoCupon());
        model.addAttribute("ahorroEstimado", tarifa.subtotal().subtract(tarifa.total()).subtract(tarifa.descuentoCupon()));
        model.addAttribute("fechaInicioIso", hoy.toString());
        model.addAttribute("fechaInicio", hoy.format(FECHA));
        model.addAttribute("fechaFinEstimada", tarifa.fechaFin(hoy, dias).format(FECHA));
    }

    private void preservarCampos(Model model, RegistroForm datos, String metodo, String comprobante) {
        model.addAttribute("nombres", datos.nombres());
        model.addAttribute("apellidos", datos.apellidos());
        model.addAttribute("dni", datos.dni());
        model.addAttribute("telefono", datos.telefono());
        model.addAttribute("genero", datos.genero());
        model.addAttribute("fechaNacimiento", datos.fechaNacimiento());
        model.addAttribute("email", datos.email());
        model.addAttribute("tipoComprobante", comprobante);
        model.addAttribute("rucFactura", datos.rucFactura());
        model.addAttribute("razonSocialFactura", datos.razonSocialFactura());
        model.addAttribute("metodoPago", metodo);
        model.addAttribute("aceptaTerminos", "true".equals(datos.aceptaTerminos()));
    }

    private String volverAlRegistro(Model model, int paso, String mensaje) {
        model.addAttribute("pasoError", paso);
        model.addAttribute("mensajeError", mensaje);
        return "register";
    }

    private static String texto(String valor) {
        return valor == null ? "" : valor.strip();
    }

    public record RegistroForm(String nombres, String apellidos, String dni, String telefono, String genero,
                               String fechaNacimiento, String email, String password, String confirmPassword,
                               String planId, String periodo, String metodoPago, String tipoComprobante,
                               String rucFactura, String razonSocialFactura, String cupon, String aceptaTerminos) {
    }

    @GetMapping("/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication != null) {
            new SecurityContextLogoutHandler().logout(request, response, authentication);
        }
        return "redirect:/login?logout=true";
    }
}
