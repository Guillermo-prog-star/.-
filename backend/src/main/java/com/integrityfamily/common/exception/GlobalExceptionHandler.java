package com.integrityfamily.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(EmailAlreadyUsedException.class)
    public ResponseEntity<ErrorResponse> handleEmailAlreadyUsedException(EmailAlreadyUsedException ex, HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("EMAIL_ALREADY_USED");
        error.setMessage(ex.getMessage());
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException ex, HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode(ex.getCode());
        error.setMessage(ex.getMessage());
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());

        return ResponseEntity.status(ex.getStatus()).body(error);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFoundException(NotFoundException ex, HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("NOT_FOUND");
        error.setMessage(ex.getMessage());
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("[VALIDATION] IllegalArgumentException at {}: {}", request.getRequestURI(), ex.getMessage());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("INVALID_ARGUMENT");
        error.setMessage(ex.getMessage());
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex, HttpServletRequest request) {
        log.warn("[STATE] IllegalStateException at {}: {}", request.getRequestURI(), ex.getMessage());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("INVALID_STATE");
        error.setMessage(ex.getMessage());
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining(", "));

        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("VALIDATION_ERROR");
        error.setMessage("Error de validación: " + details);
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler({BadCredentialsException.class})
    public ResponseEntity<ErrorResponse> handleBadCredentials(BadCredentialsException ex, HttpServletRequest request) {
        log.warn("[AUTH] Intento de acceso con credenciales inválidas en: {}", request.getRequestURI());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("INVALID_CREDENTIALS");
        error.setMessage("Credenciales inválidas. Verifique su email y contraseña.");
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ErrorResponse> handleDisabledAccount(DisabledException ex, HttpServletRequest request) {
        log.warn("[AUTH] Cuenta deshabilitada: {}", request.getRequestURI());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("ACCOUNT_DISABLED");
        error.setMessage("La cuenta está deshabilitada. Contacte al administrador del Nodo.");
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(LockedException.class)
    public ResponseEntity<ErrorResponse> handleLockedAccount(LockedException ex, HttpServletRequest request) {
        log.warn("[AUTH] Cuenta bloqueada: {}", request.getRequestURI());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("ACCOUNT_LOCKED");
        error.setMessage("La cuenta está bloqueada temporalmente por múltiples intentos fallidos.");
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("[AUTH] Acceso denegado a: {}", request.getRequestURI());
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode("ACCESS_DENIED");
        error.setMessage("No tiene permisos para acceder a este recurso del Nodo.");
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    // ── Errores del cliente que Spring lanza antes de llegar al controller ──────────
    // Sin estos handlers caían en handleGenericException → 500 con el mensaje interno
    // (p. ej. el texto del parser de Jackson ante un JSON mal formado).

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMessageNotReadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("[REQUEST] Cuerpo ilegible en {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "El cuerpo de la solicitud no es válido o está mal formado.", request);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleBadParameter(Exception ex, HttpServletRequest request) {
        log.warn("[REQUEST] Parámetro inválido en {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                "Falta un parámetro requerido o tiene un formato inválido.", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "Método HTTP no permitido para este recurso.", request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Tipo de contenido no soportado.", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Recurso no encontrado.", request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = status.is5xxServerError() || ex.getReason() == null
                ? status.getReasonPhrase()
                : ex.getReason();
        return build(status, status.name(), message, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, HttpServletRequest request) {
        String path = request.getRequestURI();

        // 🔥 CRÍTICO: excluir Actuator completamente
        if (path.startsWith("/actuator")) {
            log.error("Actuator Error at {}: {}", path, ex.getMessage());
            throw new RuntimeException(ex);
        }

        log.error("Unhandled Exception at {}: {} - {}", path, ex.getClass().getName(), ex.getMessage(), ex);

        // El detalle queda en el log; al cliente nunca se le devuelve ex.getMessage()
        // (puede contener SQL, nombres de clases, rutas o datos internos — hallazgo 5).
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR",
                "Error interno en el sistema.", request);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse();
        error.setSuccess(false);
        error.setCode(code);
        error.setMessage(message);
        error.setPath(request.getRequestURI());
        error.setTimestamp(LocalDateTime.now().toString());
        return ResponseEntity.status(status).body(error);
    }
}

