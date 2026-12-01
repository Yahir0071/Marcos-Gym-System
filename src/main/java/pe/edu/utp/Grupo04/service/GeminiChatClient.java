package pe.edu.utp.Grupo04.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface GeminiChatClient {

    boolean estaConfigurado();

    Optional<String> generarRespuesta(String systemPrompt, String contextoGym, String mensajeUsuario);

    default Optional<String> generarRespuesta(String systemPrompt,
                                              String contextoGym,
                                              List<Map<String, String>> historial,
                                              String mensajeUsuario) {
        return generarRespuesta(systemPrompt, contextoGym, mensajeUsuario);
    }
}
