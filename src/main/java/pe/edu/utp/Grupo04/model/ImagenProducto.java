package pe.edu.utp.Grupo04.model;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

public final class ImagenProducto {

    public static final String RUTA_ARCHIVOS = "/img/productos/";
    public static final String SIN_IMAGEN = RUTA_ARCHIVOS + "whey.webp";
    private static final List<String> PREFIJOS_LOCALES = List.of(RUTA_ARCHIVOS, "/img/", "/uploads/productos/");
    private static final Pattern ARCHIVO = Pattern.compile(
            "[\\p{L}\\p{N}_][\\p{L}\\p{M}\\p{N}_. -]*\\.(?:webp|jpe?g|png)",
            Pattern.CASE_INSENSITIVE);

    private ImagenProducto() {
    }

    public static String paraGuardar(String referencia) {
        if (referencia == null || referencia.isBlank()) {
            return null;
        }
        String valor = referencia.strip();
        String archivo = extraerArchivo(valor);
        if (esArchivo(archivo)) {
            return archivo;
        }
        if (esUrlHttp(valor)) {
            return valor;
        }
        throw new IllegalArgumentException("Ingresa un nombre de archivo de imagen o una URL completa (https://...).");
    }

    public static String paraMostrar(String referencia) {
        if (referencia == null) {
            return null;
        }
        String valor = referencia.strip();
        if (esArchivo(valor)) {
            return RUTA_ARCHIVOS + valor;
        }
        if (esUrlHttp(valor) || (valor.startsWith("/") && esArchivo(extraerArchivo(valor)))) {
            return valor;
        }
        return null;
    }

    private static String extraerArchivo(String valor) {
        for (String prefijo : PREFIJOS_LOCALES) {
            if (valor.startsWith(prefijo)) {
                return valor.substring(prefijo.length());
            }
        }
        return valor;
    }

    private static boolean esArchivo(String valor) {
        return !valor.contains("..") && ARCHIVO.matcher(valor).matches();
    }

    private static boolean esUrlHttp(String valor) {
        if (valor.isEmpty() || valor.startsWith("/")) {
            return false;
        }
        try {
            URI uri = URI.create(valor);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
