package pe.edu.utp.Grupo04.service.impl;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.model.Membresia;
import pe.edu.utp.Grupo04.model.RegistroAcceso;
import pe.edu.utp.Grupo04.model.Socio;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import pe.edu.utp.Grupo04.model.enums.FranjaHoraria;
import pe.edu.utp.Grupo04.repository.RegistroAccesoRepository;
import pe.edu.utp.Grupo04.service.AccesoService;
import pe.edu.utp.Grupo04.service.AfluenciaService;
import pe.edu.utp.Grupo04.service.CongelamientoService;
import pe.edu.utp.Grupo04.service.MembresiaService;
import pe.edu.utp.Grupo04.service.SocioService;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Transactional
public class AccesoServiceImpl implements AccesoService {

    public static final ZoneId ZONA_GIMNASIO = ZoneId.of("America/Lima");
    public static final int CAPACIDAD_MAXIMA = AfluenciaService.CAPACIDAD_MAXIMA;
    public static final int MINUTOS_EXPIRACION_QR = 5;
    public static final int MINUTOS_COOLDOWN_SOCIO = 60;
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("hh:mm a");
    private static final Pattern TOKEN_QR_PATTERN = Pattern.compile("(EG-[A-Z0-9]+)");

    private final SocioService socioService;
    private final MembresiaService membresiaService;
    private final CongelamientoService congelamientoService;
    private final AfluenciaService afluenciaService;
    private final RegistroAccesoRepository registroAccesoRepository;
    private final Clock clock;
    private final boolean validarHorario;

    @Autowired
    public AccesoServiceImpl(SocioService socioService,
                             MembresiaService membresiaService,
                             CongelamientoService congelamientoService,
                             AfluenciaService afluenciaService,
                             RegistroAccesoRepository registroAccesoRepository,
                             @Value("${app.torniquete.validar-horario:true}") boolean validarHorario) {
        this(socioService, membresiaService, congelamientoService, afluenciaService,
                registroAccesoRepository, Clock.system(ZONA_GIMNASIO), validarHorario);
    }

    public AccesoServiceImpl(SocioService socioService,
                             MembresiaService membresiaService,
                             CongelamientoService congelamientoService,
                             AfluenciaService afluenciaService,
                             RegistroAccesoRepository registroAccesoRepository,
                             Clock clock,
                             boolean validarHorario) {
        this.socioService = socioService;
        this.membresiaService = membresiaService;
        this.congelamientoService = congelamientoService;
        this.afluenciaService = afluenciaService;
        this.registroAccesoRepository = registroAccesoRepository;
        this.clock = clock;
        this.validarHorario = validarHorario;
    }

    @Override
    public Map<String, Object> generarPaseQr(String username) {
        Socio socio = buscarSocio(username);
        if (socio == null) {
            return Map.of(
                    "success", false,
                    "mensaje", "Socio no registrado en el sistema."
            );
        }

        LocalDateTime ahora = LocalDateTime.now(clock);
        List<RegistroAcceso> previosEmitidos = registroAccesoRepository.findBySocioIdAndEstado(socio.getId(), "EMITIDO");
        if (previosEmitidos != null && !previosEmitidos.isEmpty()) {
            for (RegistroAcceso previo : previosEmitidos) {
                previo.setEstado("REEMPLAZADO");
                previo.setFechaUso(ahora);
                previo.setMotivo("Reemplazado por nuevo QR");
            }
            registroAccesoRepository.saveAll(previosEmitidos);
        }

        String token = "EG-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);

        RegistroAcceso acceso = new RegistroAcceso();
        acceso.setSocio(socio);
        acceso.setQrToken(token);
        acceso.setEstado("EMITIDO");
        acceso.setFechaEmision(ahora);
        acceso.setFechaExpiracion(ahora.plusMinutes(MINUTOS_EXPIRACION_QR));
        registroAccesoRepository.save(acceso);

        String contenidoQr = "ENERGY GYM SOCIO " + socio.getId() + " " + token;
        return Map.of(
                "success", true,
                "token", token,
                "contenidoQr", contenidoQr,
                "expiraEnSegundos", MINUTOS_EXPIRACION_QR * 60,
                "sede", "Sede Las Américas, Ate"
        );
    }

    @Override
    public Map<String, Object> validarAcceso(String username, String qrToken) {
        Socio socio = buscarSocio(username);
        if (socio == null) {
            return denegado("Acceso denegado: Socio no registrado en el sistema.", null);
        }

        String token = extraerTokenQr(qrToken);
        if (token == null) {
            return denegado("Código QR inválido o vacío.", socio);
        }

        LocalDateTime ahora = LocalDateTime.now(clock);
        RegistroAcceso pase = registroAccesoRepository.findLockedByQrToken(token).orElse(null);
        if (pase == null || pase.getSocio() == null || !pase.getSocio().getId().equals(socio.getId())) {
            return denegado("Código QR inválido o no pertenece a tu cuenta.", socio);
        }

        Map<String, Object> errorToken = validarEstadoYVigenciaToken(pase, ahora);
        if (errorToken != null) {
            return errorToken;
        }

        LocalDate hoy = ahora.toLocalDate();
        Optional<Membresia> memOpt = filtrarMembresiaVigente(membresiaService.obtenerMembresiaActivaPorUsername(username), hoy);
        return procesarValidacionIngreso(socio, pase, memOpt, ahora, "Ingreso válido");
    }

    @Override
    public Map<String, Object> validarAccesoPorQr(String codigoEscaneado) {
        return validarAccesoPorQr(codigoEscaneado, "ENTRADA");
    }

    @Override
    public Map<String, Object> validarAccesoPorQr(String codigoEscaneado, String tipoMovimiento) {
        String token = extraerTokenQr(codigoEscaneado);
        if (token == null) {
            return denegado("Escanea un código QR válido de Energy Gym.", null);
        }

        RegistroAcceso pase = registroAccesoRepository.findLockedByQrToken(token).orElse(null);
        if (pase == null || pase.getSocio() == null) {
            return denegado("Código QR no reconocido en el sistema.", null);
        }

        Socio socio = pase.getSocio();
        LocalDateTime ahora = LocalDateTime.now(clock);
        Map<String, Object> errorToken = validarEstadoYVigenciaToken(pase, ahora);
        if (errorToken != null) {
            return errorToken;
        }

        LocalDate hoy = ahora.toLocalDate();
        if ("SALIDA".equalsIgnoreCase(tipoMovimiento != null ? tipoMovimiento.strip() : "")) {
            return procesarValidacionSalida(socio, pase, ahora, hoy);
        }

        Optional<Membresia> memOpt = obtenerMembresiaVigentePorSocioId(socio.getId(), hoy);
        return procesarValidacionIngreso(socio, pase, memOpt, ahora, "Ingreso validado en recepción");
    }

    private Map<String, Object> procesarValidacionSalida(Socio socio,
                                                         RegistroAcceso pase,
                                                         LocalDateTime ahora,
                                                         LocalDate hoy) {
        Optional<RegistroAcceso> ingresoOpt = buscarIngresoAbiertoHoy(socio.getId(), hoy);
        if (ingresoOpt.isEmpty()) {
            return registrarDenegado(pase, ahora, "Sin ingreso activo",
                    "El socio no tiene un ingreso activo registrado hoy en el gimnasio.");
        }

        RegistroAcceso ingresoActivo = ingresoOpt.get();
        ingresoActivo.setFechaSalida(ahora);
        registroAccesoRepository.save(ingresoActivo);

        FranjaHoraria franjaSalida = ingresoActivo.getFranjaHoraria() != null
                ? ingresoActivo.getFranjaHoraria()
                : determinarFranja(ahora.toLocalTime());
        int nuevaConcurrencia = afluenciaService.decrementarPorSalida(hoy, franjaSalida);

        pase.setEstado("SALIDA");
        pase.setFranjaHoraria(franjaSalida);
        pase.setFechaUso(ahora);
        pase.setMotivo("Salida validada en recepción");
        registroAccesoRepository.save(pase);

        String horaActual = ahora.toLocalTime().format(HORA_FMT);
        String etiquetaFranja = etiquetaFranja(franjaSalida);
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("success", true);
        respuesta.put("status", "SALIDA_REGISTRADA");
        respuesta.put("tipoMovimiento", "SALIDA");
        respuesta.put("mensaje", "Salida registrada. Afluencia " + etiquetaFranja + ": " + nuevaConcurrencia + "/" + CAPACIDAD_MAXIMA + ".");
        respuesta.put("sede", "Sede Las Américas, Ate - Salida Central");
        respuesta.put("hora", horaActual);
        respuesta.put("franja", franjaSalida.name());
        respuesta.put("concurrencia", nuevaConcurrencia);
        respuesta.put("capacidadMaxima", CAPACIDAD_MAXIMA);
        respuesta.put("socioNombre", nombreCompleto(socio));
        if (socio.getDni() != null && !socio.getDni().isBlank()) {
            respuesta.put("socioDni", socio.getDni());
        }
        return respuesta;
    }

    private Optional<RegistroAcceso> buscarIngresoAbiertoHoy(Long socioId, LocalDate hoy) {
        return registroAccesoRepository
                .findTopBySocioIdAndEstadoAndFechaSalidaIsNullOrderByFechaUsoDesc(socioId, "PERMITIDO")
                .filter(r -> r.getFechaUso() != null && r.getFechaUso().toLocalDate().equals(hoy));
    }

    private Map<String, Object> validarEstadoYVigenciaToken(RegistroAcceso pase, LocalDateTime ahora) {
        Socio socio = pase.getSocio();
        if (!"EMITIDO".equals(pase.getEstado())) {
            return denegado("Este código QR ya fue utilizado. El socio debe regenerar su carnet.", socio);
        }
        if (pase.getFechaExpiracion() != null && ahora.isAfter(pase.getFechaExpiracion())) {
            pase.setEstado("EXPIRADO");
            pase.setFechaUso(ahora);
            pase.setMotivo("QR expirado");
            registroAccesoRepository.save(pase);
            return denegado("El código QR ha expirado. El socio debe regenerar su carnet.", socio);
        }
        return null;
    }

    private Map<String, Object> procesarValidacionIngreso(Socio socio,
                                                          RegistroAcceso pase,
                                                          Optional<Membresia> memOpt,
                                                          LocalDateTime ahora,
                                                          String motivoExito) {
        LocalDate hoy = ahora.toLocalDate();
        if (socio.getUsuario() != null && Boolean.FALSE.equals(socio.getUsuario().getActivo())) {
            return registrarDenegado(pase, ahora, "Cuenta de socio inactiva",
                    "Acceso denegado: La cuenta del socio se encuentra inactiva. Consulta en recepción.");
        }
        if (validarHorario && !estaAbierto(ahora)) {
            return registrarDenegado(pase, ahora, "Fuera de horario de atención",
                    "Sede cerrada en este horario (Lun–Vie 06:00–23:00, Sáb 07:00–20:00, Dom 08:00–14:00).");
        }

        boolean congelada = memOpt.map(m -> congelamientoService.membresiaCongelada(m.getId(), hoy)).orElse(false);
        if (memOpt.isEmpty() || congelada) {
            String msg = congelada
                    ? "La membresía está en pausa en esta fecha."
                    : "Acceso denegado: El socio no cuenta con una membresía activa y vigente en el gimnasio.";
            return registrarDenegado(pase, ahora, congelada ? "Membresía congelada" : "Sin membresía activa", msg);
        }

        if (buscarIngresoAbiertoHoy(socio.getId(), hoy).isPresent()) {
            return registrarDenegado(pase, ahora, "Socio ya dentro del gimnasio",
                    "Este socio ya registró ingreso y sigue dentro del gimnasio. Debe marcar salida antes de volver a ingresar.");
        }

        Optional<RegistroAcceso> ultimoIngreso = registroAccesoRepository
                .findTopBySocioIdAndEstadoOrderByFechaUsoDesc(socio.getId(), "PERMITIDO");
        if (ultimoIngreso.isPresent() && ultimoIngreso.get().getFechaUso() != null) {
            LocalDateTime finCooldown = ultimoIngreso.get().getFechaUso().plusMinutes(MINUTOS_COOLDOWN_SOCIO);
            if (finCooldown.isAfter(ahora)) {
                long minRestantes = Math.max(1, Duration.between(ahora, finCooldown).toMinutes());
                return registrarDenegado(pase, ahora, "Cooldown activo",
                        "Ya registró un ingreso reciente. Espera " + minRestantes + " min antes de volver a escanear.");
            }
        }

        FranjaHoraria franja = determinarFranja(ahora.toLocalTime());
        int concurrenciaActual = afluenciaService.listarPorFecha(hoy).stream()
                .filter(r -> r.getFranjaHoraria() == franja && r.getConcurrenciaAprox() != null)
                .mapToInt(r -> Math.max(0, r.getConcurrenciaAprox()))
                .findFirst()
                .orElse(0);
        if (concurrenciaActual >= CAPACIDAD_MAXIMA) {
            return registrarDenegado(pase, ahora, "Aforo completo",
                    "Aforo completo en esta franja (" + CAPACIDAD_MAXIMA + "/" + CAPACIDAD_MAXIMA + ").");
        }

        int nuevaConcurrencia = afluenciaService.incrementarPorAcceso(hoy, franja, CAPACIDAD_MAXIMA);
        pase.setEstado("PERMITIDO");
        pase.setFranjaHoraria(franja);
        pase.setFechaUso(ahora);
        pase.setMotivo(motivoExito);
        registroAccesoRepository.save(pase);

        String horaActual = ahora.toLocalTime().format(HORA_FMT);
        String etiquetaFranja = etiquetaFranja(franja);
        String planNombre = memOpt.get().getPlan() != null ? memOpt.get().getPlan().getNombre() : "Membresía activa";

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("success", true);
        respuesta.put("status", "CONCEDIDO");
        respuesta.put("tipoMovimiento", "ENTRADA");
        respuesta.put("mensaje", "Acceso concedido. Afluencia " + etiquetaFranja + ": " + nuevaConcurrencia + "/" + CAPACIDAD_MAXIMA + ".");
        respuesta.put("sede", "Sede Las Américas, Ate - Ingreso Central");
        respuesta.put("hora", horaActual);
        respuesta.put("franja", franja.name());
        respuesta.put("concurrencia", nuevaConcurrencia);
        respuesta.put("capacidadMaxima", CAPACIDAD_MAXIMA);
        respuesta.put("socioNombre", nombreCompleto(socio));
        if (socio.getDni() != null && !socio.getDni().isBlank()) {
            respuesta.put("socioDni", socio.getDni());
        }
        respuesta.put("planNombre", planNombre);
        return respuesta;
    }

    private Optional<Membresia> obtenerMembresiaVigentePorSocioId(Long socioId, LocalDate hoy) {
        List<Membresia> membresias = membresiaService.listarPorSocioId(socioId);
        Optional<Membresia> activa = membresias.stream()
                .filter(m -> esMembresiaVigente(m, hoy))
                .max(Comparator.comparing(Membresia::getFechaFin)
                        .thenComparing(m -> m.getId() != null ? m.getId() : 0L));
        if (activa.isPresent()) {
            return activa;
        }
        boolean tieneRenovacionIniciada = membresias.stream()
                .anyMatch(m -> m != null
                        && m.getEstado() == EstadoMembresia.PENDIENTE
                        && m.getCodigoPreinscripcion() == null
                        && m.getFechaInicio() != null && !m.getFechaInicio().isAfter(hoy)
                        && m.getFechaFin() != null && !m.getFechaFin().isBefore(hoy));
        if (tieneRenovacionIniciada) {
            membresiaService.sincronizarEstadosVencimiento();
            return membresiaService.listarPorSocioId(socioId).stream()
                    .filter(m -> esMembresiaVigente(m, hoy))
                    .max(Comparator.comparing(Membresia::getFechaFin)
                            .thenComparing(m -> m.getId() != null ? m.getId() : 0L));
        }
        return Optional.empty();
    }

    private static Optional<Membresia> filtrarMembresiaVigente(Optional<Membresia> memOpt, LocalDate hoy) {
        return memOpt.filter(m -> esMembresiaVigente(m, hoy));
    }

    private static boolean esMembresiaVigente(Membresia m, LocalDate hoy) {
        return m != null
                && m.getEstado() == EstadoMembresia.ACTIVA
                && m.getFechaInicio() != null
                && !m.getFechaInicio().isAfter(hoy)
                && m.getFechaFin() != null
                && !m.getFechaFin().isBefore(hoy);
    }

    public static String extraerTokenQr(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalizado = raw.strip().toUpperCase(Locale.ROOT);
        Matcher matcher = TOKEN_QR_PATTERN.matcher(normalizado);
        return matcher.find() ? matcher.group(1) : null;
    }

    public static boolean estaAbierto(LocalDateTime fechaHora) {
        DayOfWeek dia = fechaHora.getDayOfWeek();
        LocalTime hora = fechaHora.toLocalTime();
        return switch (dia) {
            case SATURDAY -> !hora.isBefore(LocalTime.of(7, 0)) && hora.isBefore(LocalTime.of(20, 0));
            case SUNDAY -> !hora.isBefore(LocalTime.of(8, 0)) && hora.isBefore(LocalTime.of(14, 0));
            default -> !hora.isBefore(LocalTime.of(6, 0)) && hora.isBefore(LocalTime.of(23, 0));
        };
    }

    public static FranjaHoraria determinarFranja(LocalTime hora) {
        if (hora.isBefore(LocalTime.of(11, 0))) {
            return FranjaHoraria.MANANA;
        }
        if (hora.isBefore(LocalTime.of(16, 0))) {
            return FranjaHoraria.MEDIODIA;
        }
        return FranjaHoraria.TARDE_NOCHE;
    }

    private Socio buscarSocio(String username) {
        if (username == null || username.isBlank() || "anonymousUser".equals(username)) {
            return null;
        }
        return socioService.buscarPorUsername(username).orElse(null);
    }

    private Map<String, Object> registrarDenegado(RegistroAcceso pase, LocalDateTime ahora, String motivo, String mensaje) {
        Socio socio = null;
        if (pase != null) {
            socio = pase.getSocio();
            pase.setEstado("DENEGADO");
            pase.setFechaUso(ahora);
            pase.setMotivo(motivo);
            registroAccesoRepository.save(pase);
        }
        return denegado(mensaje, socio);
    }

    private Map<String, Object> denegado(String mensaje, Socio socio) {
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("success", false);
        respuesta.put("status", "DENEGADO");
        respuesta.put("mensaje", mensaje);
        respuesta.put("sede", "Sede Las Américas, Ate");
        if (socio != null) {
            String nombre = nombreCompleto(socio);
            if (!nombre.isBlank()) {
                respuesta.put("socioNombre", nombre);
            }
            if (socio.getDni() != null && !socio.getDni().isBlank()) {
                respuesta.put("socioDni", socio.getDni());
            }
        }
        return respuesta;
    }

    private static String nombreCompleto(Socio socio) {
        String n = socio.getNombres() != null ? socio.getNombres().trim() : "";
        String a = socio.getApellidos() != null ? socio.getApellidos().trim() : "";
        return (n + " " + a).trim();
    }

    private static String etiquetaFranja(FranjaHoraria franja) {
        return switch (franja) {
            case MANANA -> "Mañana (06–11h)";
            case MEDIODIA -> "Mediodía (11–16h)";
            case TARDE_NOCHE -> "Tarde-Noche (16–23h)";
        };
    }
}
