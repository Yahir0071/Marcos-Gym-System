package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.Grupo04.dto.DocumentoConsultaResponse;
import pe.edu.utp.Grupo04.service.DocumentoApiService;

/**
 * Endpoints públicos de consulta de DNI (RENIEC) y RUC (SUNAT) para autocompletado
 * en el flujo de registro por fases, delegando el token exclusivamente en backend.
 */
@RestController
@RequestMapping("/api/public")
public class DocumentoConsultaController {

    private final DocumentoApiService documentoApiService;

    public DocumentoConsultaController(DocumentoApiService documentoApiService) {
        this.documentoApiService = documentoApiService;
    }

    @GetMapping("/consulta-dni/{dni}")
    public ResponseEntity<DocumentoConsultaResponse> consultarDni(@PathVariable String dni,
                                                                  HttpServletRequest request) {
        var resultado = documentoApiService.consultarDni(dni, request.getRemoteAddr());
        return ResponseEntity.status(resultado.status())
                .cacheControl(CacheControl.noStore())
                .body(resultado.body());
    }

    @GetMapping("/consulta-ruc/{ruc}")
    public ResponseEntity<DocumentoConsultaResponse> consultarRuc(@PathVariable String ruc,
                                                                  HttpServletRequest request) {
        var resultado = documentoApiService.consultarRuc(ruc, request.getRemoteAddr());
        return ResponseEntity.status(resultado.status())
                .cacheControl(CacheControl.noStore())
                .body(resultado.body());
    }
}
