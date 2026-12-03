package pe.edu.utp.Grupo04.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import pe.edu.utp.Grupo04.dto.DocumentoConsultaResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Servicio backend para consultar DNI (RENIEC) y RUC (SUNAT) mediante un proveedor externo
 * configurado por variables de entorno (.env), sin exponer credenciales en el navegador.
 * Ante cualquier indisponibilidad o fallo de red, habilita el ingreso manual sin bloquear el registro.
 */
@Service
public class DocumentoApiService {

    private static final Logger log = LoggerFactory.getLogger(DocumentoApiService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Pattern DNI_PATTERN = Pattern.compile("[0-9]{8}");
    private static final Pattern RUC_PATTERN = Pattern.compile("[0-9]{11}");

    private static final String DEFAULT_APIS_NET_PE_DNI = "https://api.apis.net.pe/v2/reniec/dni?numero={numero}";
    private static final String DEFAULT_APIS_NET_PE_RUC = "https://api.apis.net.pe/v2/sunat/ruc?numero={numero}";
    private static final String DEFAULT_DECOLECTA_DNI = "https://api.decolecta.com/v1/reniec/dni?numero={numero}";
    private static final String DEFAULT_DECOLECTA_RUC = "https://api.decolecta.com/v1/sunat/ruc?numero={numero}";

    private static final Duration CACHE_TTL = Duration.ofMinutes(10);
    private static final int MAX_CACHE_ENTRIES = 500;
    private static final Duration RATE_WINDOW = Duration.ofMinutes(5);
    private static final int MAX_CONSULTAS_POR_VENTANA = 20;
    private static final int MAX_RATE_BUCKETS = 4096;

    private final HttpClient httpClient;
    private final Clock clock;
    private final String apiToken;
    private final String dniUrlTemplate;
    private final String rucUrlTemplate;
    private final Duration timeout;

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Map<String, RateBucket> cuotasPorIp = new ConcurrentHashMap<>();

    @Autowired
    public DocumentoApiService(
            @Value("${app.documento.provider:auto}") String provider,
            @Value("${app.documento.api-token:}") String apiToken,
            @Value("${app.documento.dni-url:}") String dniUrl,
            @Value("${app.documento.ruc-url:}") String rucUrl,
            @Value("${app.documento.timeout-seconds:5}") int timeoutSeconds,
            Clock loginClock) {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(Math.max(2, Math.min(timeoutSeconds, 15))))
                        .build(),
                loginClock,
                provider,
                apiToken,
                dniUrl,
                rucUrl,
                timeoutSeconds
        );
    }

    DocumentoApiService(HttpClient httpClient,
                        Clock clock,
                        String provider,
                        String apiToken,
                        String dniUrl,
                        String rucUrl,
                        int timeoutSeconds) {
        this.httpClient = httpClient;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.apiToken = apiToken == null ? "" : apiToken.trim();
        String proveedorNorm = provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
        boolean esDecolecta = proveedorNorm.contains("decolecta")
                || ((proveedorNorm.isEmpty() || "auto".equals(proveedorNorm)) && this.apiToken.startsWith("sk_"));
        this.dniUrlTemplate = resolverPlantillaUrl(dniUrl, esDecolecta ? DEFAULT_DECOLECTA_DNI : DEFAULT_APIS_NET_PE_DNI);
        this.rucUrlTemplate = resolverPlantillaUrl(rucUrl, esDecolecta ? DEFAULT_DECOLECTA_RUC : DEFAULT_APIS_NET_PE_RUC);
        this.timeout = Duration.ofSeconds(Math.max(2, Math.min(timeoutSeconds, 15)));
    }

    public boolean estaConfigurado() {
        return !apiToken.isBlank();
    }

    public ResultadoConsulta consultarDni(String dni) {
        return consultarDni(dni, null);
    }

    public ResultadoConsulta consultarDni(String dni, String clientIp) {
        String limpio = limpiar(dni);
        if (!DNI_PATTERN.matcher(limpio).matches()) {
            return new ResultadoConsulta(
                    HttpStatus.BAD_REQUEST,
                    DocumentoConsultaResponse.formatoInvalido("DNI", limpio,
                            "El DNI debe tener exactamente 8 dígitos numéricos.")
            );
        }
        return consultar("DNI", limpio, dniUrlTemplate, clientIp);
    }

    public ResultadoConsulta consultarRuc(String ruc) {
        return consultarRuc(ruc, null);
    }

    public ResultadoConsulta consultarRuc(String ruc, String clientIp) {
        String limpio = limpiar(ruc);
        if (!RUC_PATTERN.matcher(limpio).matches()) {
            return new ResultadoConsulta(
                    HttpStatus.BAD_REQUEST,
                    DocumentoConsultaResponse.formatoInvalido("RUC", limpio,
                            "El RUC debe tener exactamente 11 dígitos numéricos.")
            );
        }
        return consultar("RUC", limpio, rucUrlTemplate, clientIp);
    }

    private ResultadoConsulta consultar(String tipo, String numero, String urlTemplate, String clientIp) {
        Instant ahora = clock.instant();
        String cacheKey = tipo + ":" + numero;
        CacheEntry enCache = cache.get(cacheKey);
        if (enCache != null && enCache.expira().isAfter(ahora)) {
            return new ResultadoConsulta(HttpStatus.OK, enCache.response());
        }

        if (!consumirCuota(clientIp, ahora)) {
            return new ResultadoConsulta(
                    HttpStatus.TOO_MANY_REQUESTS,
                    DocumentoConsultaResponse.limiteExcedido(tipo, numero)
            );
        }

        if (!estaConfigurado()) {
            return new ResultadoConsulta(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    DocumentoConsultaResponse.noDisponible(tipo, numero,
                            "La consulta automática de " + tipo + " no está configurada. Puedes ingresar los datos manualmente.")
            );
        }

        try {
            URI uri = construirUri(urlTemplate, numero);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiToken)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();

            if (status == 404 || status == 422) {
                return new ResultadoConsulta(
                        HttpStatus.NOT_FOUND,
                        DocumentoConsultaResponse.noEncontrado(tipo, numero,
                                "DNI".equals(tipo)
                                        ? "No encontramos registros para este DNI. Puedes escribir tus nombres y apellidos manualmente."
                                        : "No encontramos registros para este RUC. Puedes ingresar la razón social manualmente.")
                );
            }

            if (status < 200 || status >= 300) {
                log.warn("Proveedor externo de {} respondió HTTP {}. Se habilita ingreso manual.", tipo, status);
                return new ResultadoConsulta(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        DocumentoConsultaResponse.noDisponible(tipo, numero,
                                "El servicio de validación no respondió en este momento. Puedes ingresar los datos manualmente sin problema.")
                );
            }

            DocumentoConsultaResponse parsed = "DNI".equals(tipo)
                    ? parsearDni(numero, response.body())
                    : parsearRuc(numero, response.body());

            if (parsed == null) {
                return new ResultadoConsulta(
                        HttpStatus.NOT_FOUND,
                        DocumentoConsultaResponse.noEncontrado(tipo, numero,
                                "No se obtuvieron datos completos para este " + tipo + ". Completa los campos manualmente.")
                );
            }

            guardarEnCache(cacheKey, parsed, ahora);
            return new ResultadoConsulta(HttpStatus.OK, parsed);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Consulta de {} interrumpida. Se habilita ingreso manual.", tipo);
            return new ResultadoConsulta(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    DocumentoConsultaResponse.noDisponible(tipo, numero,
                            "No se pudo conectar con el servicio de validación. Ingresa tus datos manualmente.")
            );
        } catch (Exception ex) {
            log.warn("No se pudo consultar {} en proveedor externo ({}). Se habilita ingreso manual.",
                    tipo, ex.getClass().getSimpleName());
            return new ResultadoConsulta(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    DocumentoConsultaResponse.noDisponible(tipo, numero,
                            "No hubo conexión con el servicio de validación. Puedes continuar ingresando tus datos manualmente.")
            );
        }
    }

    private DocumentoConsultaResponse parsearDni(String dni, String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        JsonNode root = JSON.readTree(body);
        JsonNode data = root.has("data") && root.get("data").isObject() ? root.get("data") : root;

        String nombres = primerTexto(data, "nombres", "first_name", "nombre");
        String paterno = primerTexto(data, "apellidoPaterno", "apellido_paterno", "first_last_name");
        String materno = primerTexto(data, "apellidoMaterno", "apellido_materno", "second_last_name");
        String apellidos = combinarApellidos(paterno, materno, primerTexto(data, "apellidos"));

        if (nombres.isEmpty() && apellidos.isEmpty()) {
            String completo = primerTexto(data, "nombreCompleto", "full_name", "nombre_completo");
            if (!completo.isEmpty()) {
                String[] partes = completo.split("\\s+");
                if (partes.length >= 3) {
                    paterno = partes[0];
                    materno = partes[1];
                    apellidos = (paterno + " " + materno).trim();
                    nombres = String.join(" ", java.util.Arrays.copyOfRange(partes, 2, partes.length));
                } else {
                    nombres = completo;
                }
            }
        }

        if (nombres.isEmpty() && apellidos.isEmpty()) {
            return null;
        }
        return DocumentoConsultaResponse.dniEncontrado(
                dni,
                truncar(nombres, 100),
                truncar(apellidos, 100),
                paterno.isEmpty() ? null : truncar(paterno, 60),
                materno.isEmpty() ? null : truncar(materno, 60)
        );
    }

    private DocumentoConsultaResponse parsearRuc(String ruc, String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        JsonNode root = JSON.readTree(body);
        JsonNode data = root.has("data") && root.get("data").isObject() ? root.get("data") : root;

        String razonSocial = primerTexto(data, "razonSocial", "razon_social", "nombre", "nombre_o_razon_social");
        if (razonSocial.isEmpty()) {
            return null;
        }
        String estado = primerTexto(data, "estado", "status");
        String condicion = primerTexto(data, "condicion", "condition");
        return DocumentoConsultaResponse.rucEncontrado(
                ruc,
                truncar(razonSocial, 120),
                estado.isEmpty() ? null : truncar(estado, 40),
                condicion.isEmpty() ? null : truncar(condicion, 40)
        );
    }

    private synchronized boolean consumirCuota(String clientIp, Instant ahora) {
        if (clientIp == null || clientIp.isBlank()) {
            return true;
        }
        cuotasPorIp.values().removeIf(bucket -> !bucket.hasta().isAfter(ahora));
        if (cuotasPorIp.size() >= MAX_RATE_BUCKETS && !cuotasPorIp.containsKey(clientIp)) {
            return false;
        }
        RateBucket actual = cuotasPorIp.get(clientIp);
        if (actual == null || !actual.hasta().isAfter(ahora)) {
            cuotasPorIp.put(clientIp, new RateBucket(1, ahora.plus(RATE_WINDOW)));
            return true;
        }
        if (actual.usadas() >= MAX_CONSULTAS_POR_VENTANA) {
            return false;
        }
        cuotasPorIp.put(clientIp, new RateBucket(actual.usadas() + 1, actual.hasta()));
        return true;
    }

    private void guardarEnCache(String key, DocumentoConsultaResponse response, Instant ahora) {
        cache.entrySet().removeIf(entry -> !entry.getValue().expira().isAfter(ahora));
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            cache.clear();
        }
        cache.put(key, new CacheEntry(response, ahora.plus(CACHE_TTL)));
    }

    private static URI construirUri(String template, String numero) {
        String url = template.contains("{numero}")
                ? template.replace("{numero}", numero)
                : template + numero;
        return URI.create(url);
    }

    private static String resolverPlantillaUrl(String configured, String fallback) {
        return (configured == null || configured.isBlank()) ? fallback : configured.trim();
    }

    private static String primerTexto(JsonNode node, String... keys) {
        for (String key : keys) {
            JsonNode value = node.path(key);
            if (value.isString()) {
                String text = normalizarEspacios(value.asString());
                if (!text.isEmpty() && !"-".equals(text)) {
                    return text;
                }
            }
        }
        return "";
    }

    private static String combinarApellidos(String paterno, String materno, String fallback) {
        String combinado = normalizarEspacios((paterno + " " + materno).trim());
        return combinado.isEmpty() ? fallback : combinado;
    }

    private static String limpiar(String valor) {
        return valor == null ? "" : valor.strip();
    }

    private static String normalizarEspacios(String valor) {
        return valor == null ? "" : valor.trim().replaceAll("\\s+", " ");
    }

    private static String truncar(String valor, int max) {
        return valor.length() <= max ? valor : valor.substring(0, max).trim();
    }

    public record ResultadoConsulta(HttpStatus status, DocumentoConsultaResponse body) {}

    private record CacheEntry(DocumentoConsultaResponse response, Instant expira) {}

    private record RateBucket(int usadas, Instant hasta) {}
}
