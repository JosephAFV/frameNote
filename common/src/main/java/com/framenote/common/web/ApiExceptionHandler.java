package com.framenote.common.web;

import com.framenote.common.domain.*;
import java.util.Map;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Traduce los errores del dominio a respuestas HTTP con un formato uniforme: {"error", "code"}.
 * El cliente interno hace la traducción inversa, así un error de otro servicio llega igual al navegador.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(RuleViolationException.class)
    ResponseEntity<Map<String, String>> rule(RuleViolationException e) {
        return body(HttpStatus.BAD_REQUEST, "RULE_VIOLATION", e.getMessage());
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    ResponseEntity<Map<String, String>> authentication(AuthenticationFailedException e) {
        return body(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED", e.getMessage());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<Map<String, String>> missingHeader(MissingRequestHeaderException e) {
        if ("X-Account-Id".equalsIgnoreCase(e.getHeaderName())) {
            return body(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED",
                    "Acceso permitido únicamente a través del API Gateway autenticado");
        }
        return body(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Falta encabezado requerido: " + e.getHeaderName());
    }

    @ExceptionHandler(ForbiddenException.class)
    ResponseEntity<Map<String, String>> forbidden(RuntimeException e) {
        return body(HttpStatus.FORBIDDEN, "FORBIDDEN", e.getMessage() == null ? "Acceso denegado" : e.getMessage());
    }

    @ExceptionHandler({NotFoundException.class, NoSuchElementException.class, NoResourceFoundException.class})
    ResponseEntity<Map<String, String>> missing(Exception e) {
        return body(HttpStatus.NOT_FOUND, "NOT_FOUND", e instanceof NotFoundException ? e.getMessage() : "Recurso no encontrado");
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    ResponseEntity<Map<String, String>> unavailable(ServiceUnavailableException e) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", e.getMessage());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestCookieException.class})
    ResponseEntity<Map<String, String>> validation(Exception e) {
        return body(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Datos inválidos o incompletos");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge(Exception e) {
        return body(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "El archivo supera el tamaño máximo permitido");
    }

    @ExceptionHandler(MultipartException.class)
    ResponseEntity<Map<String, String>> multipart(Exception e) {
        return body(HttpStatus.BAD_REQUEST, "INVALID_UPLOAD", "No se pudo recibir el archivo");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, String>> method(Exception e) {
        return body(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Método no permitido");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> unexpected(Exception e) {
        log.error("Error no controlado", e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Ocurrió un error inesperado. Intenta de nuevo.");
    }

    private static ResponseEntity<Map<String, String>> body(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message, "code", code));
    }
}
