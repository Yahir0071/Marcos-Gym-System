package pe.edu.utp.Grupo04.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import pe.edu.utp.Grupo04.exception.AccesoDenegadoException;
import pe.edu.utp.Grupo04.exception.RecursoNoEncontradoException;
import pe.edu.utp.Grupo04.exception.StockInsuficienteException;
import pe.edu.utp.Grupo04.exception.ValidacionNegocioException;
import pe.edu.utp.Grupo04.security.ApiSecurityError;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * M02: Manejador global centralizado de excepciones y validaciones.
 * Devuelve JSON estructurado en rutas API y delega páginas de error HTML estándar en vistas web MVC.
 */
@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    private boolean esPeticionApi(HttpServletRequest request) {
        return ApiSecurityError.esApi(request);
    }

    private Object responderWebError(HttpServletResponse response, HttpStatus status, String mensaje) throws IOException {
        response.sendError(status.value(), mensaje);
        return null;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Object handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                               HttpServletRequest request,
                                               HttpServletResponse response) throws IOException {
        Map<String, String> errores = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errores.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        log.warn("Error de validación @Valid en {}: {}", request.getRequestURI(), errores);

        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", "Datos de entrada inválidos o incompletos",
                    "errores", errores
            ));
        }

        String primerError = errores.values().stream().findFirst().orElse("Datos inválidos en el formulario.");
        return responderWebError(response, HttpStatus.BAD_REQUEST, primerError);
    }

    @ExceptionHandler(BindException.class)
    public Object handleBindException(BindException ex,
                                      HttpServletRequest request,
                                      HttpServletResponse response) throws IOException {
        Map<String, String> errores = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errores.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        log.warn("Error de binding en {}: {}", request.getRequestURI(), errores);

        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", "Datos de formulario inválidos",
                    "errores", errores
            ));
        }

        String primerError = errores.values().stream().findFirst().orElse("Datos de formulario inválidos.");
        return responderWebError(response, HttpStatus.BAD_REQUEST, primerError);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public Object handleConstraintViolation(ConstraintViolationException ex,
                                            HttpServletRequest request,
                                            HttpServletResponse response) throws IOException {
        String mensaje = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(m -> m != null && !m.isBlank())
                .findFirst()
                .orElse("Restricción de validación no cumplida.");
        log.warn("Violación de restricción en {}: {}", request.getRequestURI(), ex.getMessage());

        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", mensaje
            ));
        }
        return responderWebError(response, HttpStatus.BAD_REQUEST, mensaje);
    }

    @ExceptionHandler(StockInsuficienteException.class)
    public Object handleStockInsuficiente(StockInsuficienteException ex,
                                          HttpServletRequest request,
                                          HttpServletResponse response) throws IOException {
        log.warn("Stock insuficiente (409) en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "success", false,
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public Object handleRecursoNoEncontrado(RecursoNoEncontradoException ex,
                                            HttpServletRequest request,
                                            HttpServletResponse response) throws IOException {
        log.warn("Recurso no encontrado (404) en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "success", false,
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(AccesoDenegadoException.class)
    public Object handleAccesoDenegado(AccesoDenegadoException ex,
                                       HttpServletRequest request,
                                       HttpServletResponse response) throws IOException {
        log.warn("Acceso denegado (403) en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "success", false,
                    "error", ApiSecurityError.FORBIDDEN.error(),
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(ValidacionNegocioException.class)
    public Object handleValidacionNegocio(ValidacionNegocioException ex,
                                          HttpServletRequest request,
                                          HttpServletResponse response) throws IOException {
        log.warn("Error de regla de negocio en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Object handleIllegalArgument(IllegalArgumentException ex,
                                        HttpServletRequest request,
                                        HttpServletResponse response) throws IOException {
        log.warn("Argumento ilegal en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public Object handleIllegalState(IllegalStateException ex,
                                     HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        log.warn("Estado ilegal en {}: {}", request.getRequestURI(), ex.getMessage());
        if (esPeticionApi(request)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "mensaje", ex.getMessage()
            ));
        }
        return responderWebError(response, HttpStatus.BAD_REQUEST, ex.getMessage());
    }
}
