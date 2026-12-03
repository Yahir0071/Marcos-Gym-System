package pe.edu.utp.Grupo04.service.impl;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.Grupo04.dto.ChatbotResponseDTO;
import pe.edu.utp.Grupo04.model.Membresia;
import pe.edu.utp.Grupo04.model.Plan;
import pe.edu.utp.Grupo04.model.Producto;
import pe.edu.utp.Grupo04.model.Promocion;
import pe.edu.utp.Grupo04.model.enums.BeneficioPlan;
import pe.edu.utp.Grupo04.model.enums.EstadoMembresia;
import pe.edu.utp.Grupo04.model.enums.FranjaHoraria;
import pe.edu.utp.Grupo04.model.enums.PeriodoMembresia;
import pe.edu.utp.Grupo04.service.AfluenciaService;
import pe.edu.utp.Grupo04.service.ChatbotService;
import pe.edu.utp.Grupo04.service.CongelamientoService;
import pe.edu.utp.Grupo04.service.GeminiChatClient;
import pe.edu.utp.Grupo04.service.MembresiaService;
import pe.edu.utp.Grupo04.service.PlanService;
import pe.edu.utp.Grupo04.service.ProductoService;
import pe.edu.utp.Grupo04.service.PromocionService;
import pe.edu.utp.Grupo04.service.TarifaInscripcion;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ChatbotServiceImpl implements ChatbotService {

    private static final int MAX_MENSAJES_HISTORIAL = 6;
    private static final Duration VIGENCIA_HISTORIAL = Duration.ofHours(24);

    private static final String SYSTEM_PROMPT = """
            Eres el Coach IA oficial de Energy Gym (Sede Av. Las Américas, Ate — Lima).
            Personalidad: cálido, cercano, motivador y práctico, como un entrenador real que conversa con su alumno.
            Reglas estrictas:
            1. Responde SOLO sobre Energy Gym, rutinas de entrenamiento, técnica de ejercicios, nutrición deportiva básica, suplementos de la tienda, afluencia, horarios y gestión de membresías.
            2. Si el usuario pregunta algo ajeno al gimnasio o fitness (tareas escolares, matemáticas, programación, política, chistes, redacción de ensayos, etc.), rechaza amablemente en una sola frase indicando que solo asistes en temas de Energy Gym y entrenamiento.
            3. Sé claro y conciso (máximo 130 palabras), usa viñetas cortas con "•" si listas pasos y evita bloques de texto pesados. Responde siempre en español y sin inventar precios ni promociones que no estén en el contexto.
            """;

    private static final List<String> PALABRAS_FUERA_DE_DOMINIO = List.of(
            "resuelve esta ecuacion", "ecuacion diferencial", "derivada de", "integral de",
            "haz mi tarea", "mi tarea de", "codigo en java", "codigo en python", "programa en",
            "html y css", "consulta sql", "ensayo sobre", "historia del peru", "guerra mundial",
            "traduce al ingles", "capital de francia", "presidentes del", "algoritmo de"
    );

    private static final List<String> PALABRAS_COACH_FITNESS = List.of(
            "rutina", "ejercicio", "ejercicios", "musculo", "hipertrofia", "bajar de peso", "definicion",
            "volumen", "cardio", "pecho", "espalda", "pierna", "piernas", "hombro", "hombros",
            "biceps", "triceps", "abdomen", "dieta", "nutricion", "calorias", "entrenar",
            "series", "repeticiones", "recomiendame", "sentadilla", "press", "peso muerto"
    );

    private static final List<String> PALABRAS_TIENDA = List.of(
            "suplemento", "suplementos", "producto", "productos", "tienda", "catalogo",
            "comprar", "stock", "whey", "proteina", "proteinas", "creatina", "bcaa",
            "glutamina", "preentreno", "pre entreno", "shaker", "guantes", "cinturon",
            "straps", "barra", "bebida", "accesorio", "accesorios", "venta"
    );

    private static final List<String> RESPUESTAS_FALLBACK_VISITANTE = List.of(
            "¡Uy! No llegué a captar bien tu consulta 😅. Puedo mostrarte **planes y precios**, **suplementos con fotos**, **horarios**, **afluencia en vivo** o cómo inscribirte. ¿Por cuál empezamos?",
            "Hmm, creo que no entendí esa parte, pero estoy aquí para ayudarte 💪. Prueba eligiendo una de las opciones rápidas de abajo o pregúntame por **planes**, **tienda**, **promociones** o **horarios**.",
            "¡Hola! Todavía estoy aprendiendo algunas frases, pero domino todo sobre **Energy Gym** ⚡. Pregúntame por **tarifas**, **suplementos disponibles**, **ubicación** o **qué tan lleno está hoy**."
    );

    private final PlanService planService;
    private final PromocionService promocionService;
    private final ProductoService productoService;
    private final AfluenciaService afluenciaService;
    private final MembresiaService membresiaService;
    private final CongelamientoService congelamientoService;
    private final GeminiChatClient geminiChatClient;
    private final int limiteDiarioIa;
    private final Map<String, UsoDiario> contadorIaPorUsuario = new ConcurrentHashMap<>();
    private final Map<String, Historial> historialPorUsuario = new ConcurrentHashMap<>();

    public ChatbotServiceImpl(PlanService planService,
                              PromocionService promocionService,
                              ProductoService productoService,
                              AfluenciaService afluenciaService,
                              MembresiaService membresiaService,
                              CongelamientoService congelamientoService,
                              GeminiChatClient geminiChatClient,
                              @Value("${app.chatbot.ia-limite-diario:20}") int limiteDiarioIa) {
        this.planService = planService;
        this.promocionService = promocionService;
        this.productoService = productoService;
        this.afluenciaService = afluenciaService;
        this.membresiaService = membresiaService;
        this.congelamientoService = congelamientoService;
        this.geminiChatClient = geminiChatClient;
        this.limiteDiarioIa = Math.max(1, limiteDiarioIa);
    }

    @Override
    public ChatbotResponseDTO obtenerBienvenida(Authentication authentication) {
        ContextoUsuario ctx = resolverContextoUsuario(authentication);
        if (ctx.iaDisponible()) {
            String saludo = "¡Hola! Soy tu **Coach IA de Energy Gym** (plan **" + ctx.membresia().getPlan().getNombre()
                    + "** activo) 💪. Puedo armarte rutinas, revisar tu membresía, mostrarte suplementos con foto o ver cómo está la afluencia ahora.";
            return new ChatbotResponseDTO(
                    true,
                    saludo,
                    "IA",
                    true,
                    consultasRestantes(ctx.username()),
                    List.of("Rutina de 4 días", "¿Cómo está la afluencia?", "Mi membresía", "Ver suplementos"),
                    List.of(Map.of("texto", "Mi membresía", "url", "/cliente/mi-membresia")),
                    List.of()
            );
        }

        String saludo = "¡Hola! 👋 Soy el asistente de **Energy Gym**. Puedo mostrarte **planes**, **suplementos con foto**, **promociones**, **horarios** y la **afluencia de hoy**. Además, al activar una membresía desbloqueas el **Coach IA** para rutinas personalizadas.";
        return new ChatbotResponseDTO(
                true,
                saludo,
                "LOCAL",
                false,
                null,
                List.of("Ver planes y precios", "Ver suplementos", "¿Cómo está la afluencia?", "Horarios y ubicación"),
                List.of(
                        Map.of("texto", "Ver planes", "url", "/planes"),
                        Map.of("texto", "Ver tienda", "url", "/productos")
                ),
                List.of()
        );
    }

    @Override
    public ChatbotResponseDTO responder(String mensaje, Authentication authentication) {
        String limpio = mensaje == null ? "" : mensaje.trim();
        String normalizado = normalizar(limpio);
        ContextoUsuario ctx = resolverContextoUsuario(authentication);

        // 1. Pre-filtro anti-off-topic antes de gastar tokens
        if (esFueraDeDominio(normalizado)) {
            return new ChatbotResponseDTO(
                    true,
                    "Solo puedo ayudarte con temas relacionados con Energy Gym, membresías, horarios, suplementos y entrenamiento físico.",
                    "LOCAL",
                    ctx.iaDisponible(),
                    ctx.iaDisponible() ? consultasRestantes(ctx.username()) : null,
                    List.of("Ver planes y precios", "Ver suplementos", "¿Cómo está la afluencia?"),
                    List.of(),
                    List.of()
            );
        }

        // 2. Respuestas exactas + fuzzy desde BD (siempre gratis, rápidas y con tarjetas visuales)
        ChatbotResponseDTO respuestaLocalDirecta = resolverConsultaDirecta(normalizado, ctx);
        if (respuestaLocalDirecta != null) {
            return respuestaLocalDirecta;
        }

        // 3. Consultas abiertas / entrenamiento / fitness:
        //    - Con membresía activa -> Coach IA (Gemini) con historial corto y límite diario
        //    - Sin membresía activa -> Invita a activar plan (costo S/ 0 en APIs)
        if (ctx.iaDisponible()) {
            int restantes = consultasRestantes(ctx.username());
            if (restantes <= 0) {
                return new ChatbotResponseDTO(
                        true,
                        "Alcanzaste tu límite diario de **" + limiteDiarioIa + " consultas** con el Coach IA. Mañana se renueva automáticamente. Mientras tanto, pídelo sin problema: planes, horarios, afluencia o suplementos.",
                        "LOCAL",
                        true,
                        0,
                        List.of("¿Cómo está la afluencia?", "Ver suplementos", "Mi membresía"),
                        List.of(Map.of("texto", "Mi membresía", "url", "/cliente/mi-membresia")),
                        List.of()
                );
            }

            List<Map<String, String>> historial = obtenerHistorial(ctx.username());
            String contexto = construirContextoParaIa(ctx);
            Optional<String> respuestaIa = historial.isEmpty()
                    ? geminiChatClient.generarRespuesta(SYSTEM_PROMPT, contexto, limpio)
                    : geminiChatClient.generarRespuesta(SYSTEM_PROMPT, contexto, historial, limpio);

            if (respuestaIa.isPresent()) {
                int nuevasRestantes = registrarUsoIa(ctx.username());
                registrarHistorial(ctx.username(), limpio, respuestaIa.get());
                List<Map<String, String>> tarjetasExtra = contieneAproximado(normalizado, PALABRAS_TIENDA)
                        ? construirTarjetasProductos(buscarProductosRelacionados(normalizado, productoService.listarCatalogoActivo()), ctx.autenticado())
                        : List.of();
                return new ChatbotResponseDTO(
                        true,
                        respuestaIa.get(),
                        "IA",
                        true,
                        nuevasRestantes,
                        List.of("¿Cómo está la afluencia?", "Ver suplementos", "Mi membresía"),
                        List.of(Map.of("texto", "Ver mi rutina", "url", "/cliente/mi-membresia")),
                        tarjetasExtra
                );
            }

            // Fallback limpio si no hay GEMINI_API_KEY o falla la red
            return new ChatbotResponseDTO(
                    true,
                    "El Coach IA está descansando un momento (sin conexión) ⚡, pero igual puedo ayudarte al instante con tu membresía, afluencia, planes y suplementos.",
                    "LOCAL_FALLBACK",
                    true,
                    restantes,
                    List.of("Mi membresía", "¿Cómo está la afluencia?", "Ver suplementos", "Horarios"),
                    List.of(Map.of("texto", "Ir a Mi Membresía", "url", "/cliente/mi-membresia")),
                    List.of()
            );
        }

        if (contieneAproximado(normalizado, PALABRAS_COACH_FITNESS)) {
            return new ChatbotResponseDTO(
                    true,
                    "Las asesorías personalizadas de rutinas, ejercicios y nutrición con nuestro **Coach IA** están incluidas al activar cualquiera de nuestros planes de membresía 💪. ¡Elige tu plan y entrena con guía 24/7!",
                    "LOCAL",
                    false,
                    null,
                    List.of("Ver planes y precios", "Promociones vigentes", "Cómo inscribirme"),
                    List.of(
                            Map.of("texto", "Ver planes", "url", "/planes"),
                            Map.of("texto", "Inscribirme", "url", "/registrarse")
                    ),
                    List.of()
            );
        }

        // Búsqueda de último recurso: si el visitante escribió el nombre de un producto en catálogo (ej. "nitro", "c4", "xtend")
        List<Producto> encontrados = buscarProductosPorNombre(normalizado, productoService.listarCatalogoActivo());
        if (!encontrados.isEmpty()) {
            return responderConProductos(encontrados, ctx, "¡Sí! Encontré esto en nuestra tienda para ti:");
        }

        int idx = Math.floorMod(normalizado.hashCode(), RESPUESTAS_FALLBACK_VISITANTE.size());
        return new ChatbotResponseDTO(
                true,
                RESPUESTAS_FALLBACK_VISITANTE.get(idx),
                "LOCAL",
                false,
                null,
                List.of("Ver planes y precios", "Ver suplementos", "Horarios y ubicación", "¿Cómo está la afluencia?"),
                List.of(
                        Map.of("texto", "Ver planes", "url", "/planes"),
                        Map.of("texto", "Ver tienda", "url", "/productos")
                ),
                List.of()
        );
    }

    private ChatbotResponseDTO resolverConsultaDirecta(String norm, ContextoUsuario ctx) {
        Integer rest = ctx.iaDisponible() ? consultasRestantes(ctx.username()) : null;

        if (esSaludo(norm)) {
            return obtenerBienvenida(ctx.authentication());
        }
        if (esAgradecimientoODespedida(norm)) {
            return new ChatbotResponseDTO(
                    true,
                    "¡Con mucho gusto! 💪 Si necesitas revisar planes, suplementos o afluencia más tarde, aquí estaré. ¡A entrenar con todo!",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Ver planes y precios", "Ver suplementos", "¿Cómo está la afluencia?"),
                    List.of(),
                    List.of()
            );
        }
        if (contieneAproximado(norm, List.of("mi membresia", "mi plan", "dias restantes", "cuando vence", "congelar", "congelamiento", "pausar"))) {
            if (!ctx.autenticado()) {
                return new ChatbotResponseDTO(
                        true,
                        "Para consultar tu membresía, días restantes o solicitar una pausa (hasta 15 días), inicia sesión en tu cuenta de socio.",
                        "LOCAL", false, null,
                        List.of("Ver planes y precios", "Cómo inscribirme"),
                        List.of(Map.of("texto", "Iniciar sesión", "url", "/login")),
                        List.of()
                );
            }
            if (ctx.membresia() == null) {
                return new ChatbotResponseDTO(
                        true,
                        "Actualmente no tienes una membresía activa registrada. Puedes elegir un plan en línea o regularizar tu inscripción en recepción.",
                        "LOCAL", false, null,
                        List.of("Ver planes y precios", "Promociones vigentes"),
                        List.of(Map.of("texto", "Ver planes", "url", "/planes")),
                        List.of()
                );
            }
            long dias = membresiaService.calcularDiasRestantes(ctx.membresia());
            String estadoTexto = ctx.congelada() ? "EN PAUSA" : "ACTIVA";
            return new ChatbotResponseDTO(
                    true,
                    "Tu plan actual es **" + ctx.membresia().getPlan().getNombre() + "** (" + estadoTexto
                            + "), vigente hasta el **" + ctx.membresia().getFechaFin() + "** (**" + dias
                            + " días restantes**). Puedes gestionar pausas y tu rutina desde Mi Membresía.",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("¿Cómo está la afluencia?", "Ver suplementos"),
                    List.of(Map.of("texto", "Ir a Mi Membresía", "url", "/cliente/mi-membresia")),
                    List.of()
            );
        }
        if (contieneAproximado(norm, List.of("horario", "horarios", "hora abren", "hora cierran", "abierto", "ubicacion", "direccion", "donde queda", "donde estan", "telefono", "whatsapp", "sede", "contacto"))) {
            return new ChatbotResponseDTO(
                    true,
                    "📍 **Sede:** Av. Las Américas, Ate — Lima\n📞 **Contacto:** (01) 480-9921 / +51 987 654 321\n🕒 **Horarios:**\n• Lun–Vie: 06:00 – 23:00\n• Sábados: 07:00 – 20:00\n• Domingos y Feriados: 08:00 – 14:00\nContamos con estacionamiento, lockers y duchas.",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("¿Cómo está la afluencia?", "Ver planes y precios", "Servicios del gym"),
                    List.of(Map.of("texto", "Ver afluencia", "url", "/afluencia")),
                    List.of()
            );
        }
        if (contieneAproximado(norm, List.of("ducha", "duchas", "locker", "lockers", "estacionamiento", "cochera", "servicios", "instalaciones", "maquinas", "equipos", "matricula"))) {
            return new ChatbotResponseDTO(
                    true,
                    "En **Energy Gym** entrenas sin complicaciones ⚡:\n• **Matrícula:** S/ 0 (gratis al inscribirte)\n• **Equipos:** máquinas biomecánicas, zona de pesas libres y cardio\n• **Comodidades:** duchas, vestidores, lockers y estacionamiento\n• **Acceso rápido:** carnet digital con código QR",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Ver planes y precios", "Horarios y ubicación", "Cómo inscribirme"),
                    List.of(Map.of("texto", "Ver planes", "url", "/planes")),
                    List.of()
            );
        }
        if (contieneAproximado(norm, List.of("afluencia", "lleno", "gente", "ocupacion", "capacidad", "franja", "concurrido"))) {
            Map<FranjaHoraria, Integer> mapa = afluenciaService.obtenerAfluenciaVigente();
            int m = mapa.getOrDefault(FranjaHoraria.MANANA, 0);
            int md = mapa.getOrDefault(FranjaHoraria.MEDIODIA, 0);
            int t = mapa.getOrDefault(FranjaHoraria.TARDE_NOCHE, 0);
            int max = AccesoServiceImpl.CAPACIDAD_MAXIMA;
            String texto = String.format(Locale.ROOT,
                    "Así está la **afluencia hoy** (capacidad máx. %d personas). Elige la franja más cómoda para entrenar:",
                    max);
            List<Map<String, String>> tarjetas = List.of(
                    tarjetaAfluencia("Mañana (06:00 – 11:00)", m, max),
                    tarjetaAfluencia("Mediodía (11:00 – 16:00)", md, max),
                    tarjetaAfluencia("Tarde-Noche (16:00 – 23:00)", t, max)
            );
            return new ChatbotResponseDTO(
                    true, texto, "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Horarios y ubicación", "Ver planes y precios", "Ver suplementos"),
                    List.of(Map.of("texto", "Monitor en vivo", "url", ctx.autenticado() ? "/cliente/afluencia" : "/afluencia")),
                    tarjetas
            );
        }
        if (contieneAproximado(norm, List.of("plan", "planes", "precio", "precios", "tarifa", "tarifas", "mensual", "trimestral", "anual", "cuanto cuesta", "cuanto sale", "beneficio", "beneficios", "membresias"))) {
            List<Plan> planes = planService.listarActivos();
            if (planes.isEmpty()) {
                return new ChatbotResponseDTO(
                        true, "Por el momento no hay planes activos publicados. Consulta en recepción.",
                        "LOCAL", ctx.iaDisponible(), rest, List.of("Horarios y ubicación"), List.of(), List.of());
            }
            String nombresPlanes = planes.stream()
                    .map(Plan::getNombre)
                    .filter(n -> n != null && !n.isBlank())
                    .collect(Collectors.joining(", "));

            Set<BeneficioPlan> basicos = Set.of(
                    BeneficioPlan.MUSCULACION_PESO_LIBRE,
                    BeneficioPlan.ZONA_CARDIO_HIIT,
                    BeneficioPlan.CARNET_DIGITAL
            );

            List<Map<String, String>> tarjetas = planes.stream().limit(4).map(p -> {
                List<BeneficioPlan> todos = p.getListaBeneficios();
                List<BeneficioPlan> destacados = todos.stream()
                        .filter(b -> !basicos.contains(b))
                        .toList();
                List<BeneficioPlan> aMostrar = destacados.size() >= 2 ? destacados : todos;
                String bens = aMostrar.stream().limit(3).map(BeneficioPlan::getEtiquetaComparador)
                        .collect(Collectors.joining(" · "));
                String subtitulo;
                if (p.getDescripcion() != null && !p.getDescripcion().isBlank()) {
                    subtitulo = bens.isBlank() ? p.getDescripcion().trim() : p.getDescripcion().trim() + " · " + bens;
                } else if (!bens.isBlank()) {
                    subtitulo = bens;
                } else {
                    subtitulo = String.format(Locale.ROOT, "Trimestral S/ %.2f · Anual S/ %.2f",
                            PeriodoMembresia.TRIMESTRAL.total(p.getPrecio()), PeriodoMembresia.ANUAL.total(p.getPrecio()));
                }

                String upper = p.getNombre() == null ? "" : p.getNombre().toUpperCase(Locale.ROOT);
                String badge = upper.contains("PLUS") ? "MÁS ELEGIDO ⚡"
                        : (upper.contains("VIP") || upper.contains("PREMIUM")) ? "MÁXIMO NIVEL"
                        : "MATRÍCULA S/ 0";

                Map<String, String> card = new LinkedHashMap<>();
                card.put("tipo", "PLAN");
                card.put("titulo", p.getNombre());
                card.put("precio", String.format(Locale.ROOT, "S/ %.2f / mes", p.getPrecio()));
                card.put("subtitulo", subtitulo);
                card.put("badge", badge);
                card.put("url", p.getId() != null ? "/registrarse?planId=" + p.getId() : "/planes");
                card.put("cta", "Elegir plan");
                return card;
            }).toList();

            return new ChatbotResponseDTO(
                    true,
                    "Estos son nuestros **planes activos** (" + nombresPlanes + "), todos con **matrícula S/ 0** (Trimestral -10% · Anual -20%):",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Promociones vigentes", "Cómo inscribirme", "Ver suplementos"),
                    List.of(Map.of("texto", "Comparar planes", "url", "/planes")),
                    tarjetas
            );
        }
        if (contieneAproximado(norm, List.of("promocion", "promociones", "promo", "promos", "descuento", "descuentos", "cupon", "cupones", "oferta", "ofertas", "2x1"))) {
            List<Promocion> promos = promocionService.listarVigentes();
            String texto;
            List<Map<String, String>> tarjetas = new ArrayList<>();
            if (promos.isEmpty()) {
                texto = "Actualmente ofrecemos **-10% en modalidad Trimestral** y **-20% en modalidad Anual** en todos los planes, con matrícula gratis.";
            } else {
                texto = "¡Mira las **promociones vigentes** en Energy Gym! Aprovecha antes de que cierren:";
                for (Promocion p : promos.stream().limit(3).toList()) {
                    Map<String, String> card = new LinkedHashMap<>();
                    card.put("tipo", "PROMOCION");
                    card.put("titulo", p.getTitulo());
                    card.put("subtitulo", p.getDescripcion() != null ? p.getDescripcion() : "Promoción disponible en sede y web");
                    card.put("badge", "VIGENTE");
                    card.put("url", "/promociones");
                    card.put("cta", "Ver detalle");
                    tarjetas.add(card);
                }
            }
            return new ChatbotResponseDTO(
                    true, texto, "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Ver planes y precios", "Cómo inscribirme"),
                    List.of(Map.of("texto", "Ver promociones", "url", "/promociones")),
                    tarjetas
            );
        }
        if (contieneAproximado(norm, PALABRAS_TIENDA)) {
            if (ctx.iaDisponible() && contieneAproximado(norm, List.of("recomiend", "cual me conviene", "para ganar", "para bajar", "tomar"))) {
                return null;
            }
            List<Producto> catalogo = productoService.listarCatalogoActivo();
            if (catalogo.isEmpty()) {
                return new ChatbotResponseDTO(
                        true, "No hay productos activos en catálogo en este momento.",
                        "LOCAL", ctx.iaDisponible(), rest, List.of("Ver planes y precios"), List.of(), List.of());
            }
            List<Producto> filtrados = buscarProductosRelacionados(norm, catalogo);
            String intro = filtrados.size() < catalogo.size()
                    ? "Encontré estas opciones en nuestra **tienda Energy Gym**:"
                    : "Aquí tienes algunos **productos disponibles** en nuestra tienda:";
            return responderConProductos(filtrados, ctx, intro);
        }
        if (contieneAproximado(norm, List.of("inscribir", "inscribirme", "registro", "registrarme", "pagar", "pago", "carnet", "qr", "acceso"))) {
            return new ChatbotResponseDTO(
                    true,
                    "Inscribirte toma solo 2 minutos ⚡:\n• Elige tu plan y modalidad (**Mensual**, **Trimestral -10%** o **Anual -20%**).\n• Completa tus datos y confirma con **Pago Simulado** (activación inmediata) o **Pago en Recepción** (congela tu tarifa por 72h).\n• Al activarte recibes tu **Carnet Digital con QR** para entrar al gym.",
                    "LOCAL", ctx.iaDisponible(), rest,
                    List.of("Ver planes y precios", "Promociones vigentes", "Horarios y ubicación"),
                    List.of(Map.of("texto", "Registrarme ahora", "url", "/registrarse")),
                    List.of()
            );
        }
        return null;
    }

    private ChatbotResponseDTO responderConProductos(List<Producto> productos, ContextoUsuario ctx, String intro) {
        Integer rest = ctx.iaDisponible() ? consultasRestantes(ctx.username()) : null;
        List<Map<String, String>> tarjetas = construirTarjetasProductos(productos, ctx.autenticado());
        return new ChatbotResponseDTO(
                true,
                intro,
                "LOCAL",
                ctx.iaDisponible(),
                rest,
                List.of("Ver planes y precios", "¿Cómo está la afluencia?", "Horarios y ubicación"),
                List.of(Map.of("texto", "Ir a tienda completa", "url", ctx.autenticado() ? "/cliente/productos" : "/productos")),
                tarjetas
        );
    }

    private List<Map<String, String>> construirTarjetasProductos(List<Producto> productos, boolean autenticado) {
        return productos.stream().limit(4).map(p -> {
            int stock = p.getStock() == null ? 0 : p.getStock();
            Map<String, String> card = new LinkedHashMap<>();
            card.put("tipo", "PRODUCTO");
            card.put("titulo", p.getNombre());
            card.put("precio", String.format(Locale.ROOT, "S/ %.2f", p.getPrecio()));
            card.put("subtitulo", stock > 0 ? stock + " en stock" : "Consultar disponibilidad");
            card.put("badge", p.getCategoria() != null ? p.getCategoria().name().replace('_', ' ') : "TIENDA");
            if (p.getImagenUrl() != null && !p.getImagenUrl().isBlank()) {
                card.put("imagenUrl", p.getImagenUrl().trim());
            }
            String url = p.getId() != null
                    ? (autenticado ? "/cliente/detalle-producto?id=" + p.getId() : "/detalle-producto?id=" + p.getId())
                    : (autenticado ? "/cliente/productos" : "/productos");
            card.put("url", url);
            card.put("cta", "Ver producto");
            return card;
        }).toList();
    }

    private List<Producto> buscarProductosRelacionados(String norm, List<Producto> catalogo) {
        List<Producto> porNombre = buscarProductosPorNombre(norm, catalogo);
        return porNombre.isEmpty() ? catalogo : porNombre;
    }

    private List<Producto> buscarProductosPorNombre(String norm, List<Producto> catalogo) {
        String[] tokens = norm.split(" ");
        List<Producto> matches = new ArrayList<>();
        for (Producto p : catalogo) {
            if (p.getNombre() == null) continue;
            String nombreNorm = normalizar(p.getNombre());
            String catNorm = p.getCategoria() != null ? normalizar(p.getCategoria().name()) : "";
            for (String token : tokens) {
                if (token.length() < 3) continue;
                if (esPalabraGenericaTienda(token)) continue;
                if (nombreNorm.contains(token) || catNorm.contains(token) || coincideConPalabras(token, nombreNorm)) {
                    matches.add(p);
                    break;
                }
            }
        }
        return matches;
    }

    private static boolean esPalabraGenericaTienda(String token) {
        return List.of("suplemento", "suplementos", "producto", "productos", "tienda", "catalogo",
                "comprar", "stock", "precio", "precios", "cuanto", "cuesta", "tienen", "hay", "ver",
                "para", "que", "con", "los", "las", "una", "uno", "del", "venden", "disponibles")
                .contains(token);
    }

    private static boolean coincideConPalabras(String token, String frase) {
        if (token.length() < 5) return false;
        int maxDist = token.length() >= 9 ? 2 : 1;
        for (String palabra : frase.split(" ")) {
            if (palabra.length() >= 5 && Math.abs(palabra.length() - token.length()) <= maxDist
                    && damerauLevenshtein(token, palabra) <= maxDist) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String> tarjetaAfluencia(String franja, int personas, int max) {
        int porcentaje = pct(personas);
        String nivel = porcentaje < 45 ? "BAJA" : (porcentaje < 75 ? "MEDIA" : "ALTA");
        Map<String, String> card = new LinkedHashMap<>();
        card.put("tipo", "AFLUENCIA");
        card.put("titulo", franja);
        card.put("subtitulo", personas + " / " + max + " personas");
        card.put("porcentaje", String.valueOf(porcentaje));
        card.put("badge", nivel);
        return card;
    }

    private String construirContextoParaIa(ContextoUsuario ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Sede: Av. Las Américas, Ate — Lima. Horario: Lun–Vie 06:00–23:00, Sáb 07:00–20:00, Dom 08:00–14:00.\n");
        if (ctx.membresia() != null && ctx.membresia().getPlan() != null) {
            long dias = membresiaService.calcularDiasRestantes(ctx.membresia());
            sb.append("Socio autenticado con plan activo: ").append(ctx.membresia().getPlan().getNombre())
                    .append(" (").append(dias).append(" días restantes).\n");
        }
        Map<FranjaHoraria, Integer> afluencia = afluenciaService.obtenerAfluenciaVigente();
        sb.append("Afluencia hoy (máx. 80): Mañana=").append(afluencia.getOrDefault(FranjaHoraria.MANANA, 0))
                .append(", Mediodía=").append(afluencia.getOrDefault(FranjaHoraria.MEDIODIA, 0))
                .append(", Tarde-Noche=").append(afluencia.getOrDefault(FranjaHoraria.TARDE_NOCHE, 0)).append(".\n");

        List<Producto> prods = productoService.listarCatalogoActivo();
        if (!prods.isEmpty()) {
            sb.append("Productos en stock: ")
                    .append(prods.stream().limit(8)
                            .map(p -> p.getNombre() + " (S/ " + p.getPrecio() + ")")
                            .collect(Collectors.joining(", ")))
                    .append(".\n");
        }
        return sb.toString();
    }

    private List<Map<String, String>> obtenerHistorial(String username) {
        if (username == null) return List.of();
        Historial historial = historialPorUsuario.get(username);
        if (historial == null || !historial.vence().isAfter(Instant.now())) return List.of();
        return historial.mensajes();
    }

    private void registrarHistorial(String username, String mensajeUsuario, String respuestaBot) {
        if (username == null) return;
        historialPorUsuario.compute(username, (k, previo) -> {
            Instant ahora = Instant.now();
            Deque<Map<String, String>> cola = previo != null && previo.vence().isAfter(ahora)
                    ? new ArrayDeque<>(previo.mensajes())
                    : new ArrayDeque<>();
            cola.addLast(Map.of("role", "user", "text", mensajeUsuario));
            cola.addLast(Map.of("role", "model", "text", respuestaBot));
            while (cola.size() > MAX_MENSAJES_HISTORIAL) {
                cola.removeFirst();
            }
            return new Historial(List.copyOf(cola), ahora.plus(VIGENCIA_HISTORIAL));
        });
    }

    @Scheduled(fixedDelay = 3_600_000)
    void retirarDatosVencidos() {
        Instant ahora = Instant.now();
        LocalDate hoy = ahora.atZone(TarifaInscripcion.ZONA_LIMA).toLocalDate();
        historialPorUsuario.entrySet().removeIf(entry -> !entry.getValue().vence().isAfter(ahora));
        contadorIaPorUsuario.entrySet().removeIf(entry -> entry.getValue().fecha().isBefore(hoy));
    }

    private ContextoUsuario resolverContextoUsuario(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return new ContextoUsuario(null, null, false, null, false, false);
        }
        boolean esCliente = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_CLIENTE".equals(a.getAuthority()));
        if (!esCliente) {
            return new ContextoUsuario(auth, auth.getName(), false, null, false, false);
        }
        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        Membresia membresia = membresiaService.obtenerMembresiaActivaPorUsername(auth.getName())
                .filter(m -> m.getEstado() == EstadoMembresia.ACTIVA
                        && m.getFechaInicio() != null && !m.getFechaInicio().isAfter(hoy)
                        && m.getFechaFin() != null && !m.getFechaFin().isBefore(hoy))
                .orElse(null);
        boolean congelada = membresia != null && congelamientoService.membresiaCongelada(membresia.getId(), hoy);
        boolean iaDisponible = membresia != null && !congelada;
        return new ContextoUsuario(auth, auth.getName(), true, membresia, congelada, iaDisponible);
    }

    private int consultasRestantes(String username) {
        if (username == null) return 0;
        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        UsoDiario uso = contadorIaPorUsuario.get(username);
        if (uso == null || !hoy.equals(uso.fecha())) {
            return limiteDiarioIa;
        }
        return Math.max(0, limiteDiarioIa - uso.usadas());
    }

    private int registrarUsoIa(String username) {
        LocalDate hoy = LocalDate.now(TarifaInscripcion.ZONA_LIMA);
        UsoDiario actualizado = contadorIaPorUsuario.compute(username, (k, prev) -> {
            if (prev == null || !hoy.equals(prev.fecha())) {
                return new UsoDiario(hoy, 1);
            }
            return new UsoDiario(hoy, prev.usadas() + 1);
        });
        return Math.max(0, limiteDiarioIa - actualizado.usadas());
    }

    private static boolean esFueraDeDominio(String norm) {
        return contieneExacta(norm, PALABRAS_FUERA_DE_DOMINIO);
    }

    private static boolean esSaludo(String norm) {
        if (norm.isBlank()) return false;
        List<String> saludos = List.of("hola", "ola", "buenas", "buenos dias", "buenas tardes",
                "buenas noches", "hey", "que tal", "saludos", "ayuda", "menu", "inicio");
        if (saludos.contains(norm)) return true;
        // Acepta saludos cortos como "hola que tal" o "hola bot" sin capturar frases con consulta real
        String[] palabras = norm.split(" ");
        return palabras.length <= 3 && (palabras[0].equals("hola") || palabras[0].equals("ola") || palabras[0].equals("buenas"));
    }

    private static boolean esAgradecimientoODespedida(String norm) {
        return contieneAproximado(norm, List.of("gracias", "agradecido", "te pasaste", "chau", "chao", "adios", "hasta luego", "nos vemos"));
    }

    private static boolean contieneExacta(String texto, List<String> palabras) {
        for (String p : palabras) {
            if (texto.contains(p)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contieneAproximado(String texto, List<String> palabras) {
        if (contieneExacta(texto, palabras)) {
            return true;
        }
        String[] tokens = texto.split(" ");
        for (String clave : palabras) {
            if (clave.contains(" ") || clave.length() < 5) continue;
            int maxDist = clave.length() >= 9 ? 2 : 1;
            for (String token : tokens) {
                if (token.length() < 5) continue;
                if (Math.abs(token.length() - clave.length()) <= maxDist
                        && damerauLevenshtein(token, clave) <= maxDist) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int damerauLevenshtein(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[][] dp = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) dp[i][0] = i;
        for (int j = 0; j <= m; j++) dp[0][j] = j;
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int val = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    val = Math.min(val, dp[i - 2][j - 2] + 1);
                }
                dp[i][j] = val;
            }
        }
        return dp[n][m];
    }

    private static String normalizar(String texto) {
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        String soloAlfanum = sinTildes.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return soloAlfanum.replaceAll("([a-z])\\1{2,}", "$1");
    }

    private static int pct(int personas) {
        if (personas <= 0) return 0;
        return Math.min(100, (int) Math.round((personas * 100.0) / AccesoServiceImpl.CAPACIDAD_MAXIMA));
    }

    private record ContextoUsuario(
            Authentication authentication,
            String username,
            boolean autenticado,
            Membresia membresia,
            boolean congelada,
            boolean iaDisponible
    ) {}

    private record UsoDiario(LocalDate fecha, int usadas) {}
    private record Historial(List<Map<String, String>> mensajes, Instant vence) {}
}
