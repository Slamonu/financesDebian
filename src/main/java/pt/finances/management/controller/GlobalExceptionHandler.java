package pt.finances.management.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.ui.Model;
import org.springframework.validation.FieldError;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pt.finances.management.dto.ErrorResponseDTO;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ForbiddenException;
import pt.finances.management.exception.EmailAlreadyRegisteredException;
import pt.finances.management.exception.InvalidAuthenticationException;
import pt.finances.management.exception.InvalidCredentialsException;
import pt.finances.management.exception.PossibleDuplicateExpenseException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.exception.TooManyRequestsException;

import java.time.Instant;
import java.util.Arrays;
import java.util.stream.Collectors;

@ControllerAdvice
public class GlobalExceptionHandler {

    private final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDTO> handleValidationException(MethodArgumentNotValidException ex,
                                                                      HttpServletRequest request) {
        String message = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        return buildApiError(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseDTO> handleMalformedRequestBody(HttpMessageNotReadableException ex,
                                                                       HttpServletRequest request) {
        return buildApiError(HttpStatus.BAD_REQUEST, "Malformed request body", request);
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponseDTO> handleMultipartException(MultipartException ex,
                                                                     HttpServletRequest request) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
        if (message.contains("size") || message.contains("large") || message.contains("exceed")) {
            return buildApiError(HttpStatus.PAYLOAD_TOO_LARGE, "Uploaded file is too large", request);
        }
        return buildApiError(HttpStatus.BAD_REQUEST, "Could not process multipart upload", request);
    }

    @ExceptionHandler(InvalidAuthenticationException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvalidAuthentication(InvalidAuthenticationException ex,
                                                                       HttpServletRequest request) {
        return buildApiError(HttpStatus.UNAUTHORIZED, ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvalidCredentials(InvalidCredentialsException ex,
                                                                    HttpServletRequest request) {
        return buildApiError(HttpStatus.UNAUTHORIZED, ex.getMessage(), request);
    }

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    public ResponseEntity<ErrorResponseDTO> handleEmailAlreadyRegistered(EmailAlreadyRegisteredException ex,
                                                                        HttpServletRequest request) {
        return buildApiError(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponseDTO> handleForbidden(ForbiddenException ex,
                                                           HttpServletRequest request) {
        return buildApiError(HttpStatus.FORBIDDEN, ex.getMessage(), request);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponseDTO> handleConflict(ConflictException ex,
                                                          HttpServletRequest request) {
        return buildApiError(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /** A 409 the Expenses page handles by asking whether to save the expense anyway (#100). */
    @ExceptionHandler(PossibleDuplicateExpenseException.class)
    public ResponseEntity<ErrorResponseDTO> handlePossibleDuplicateExpense(PossibleDuplicateExpenseException ex,
                                                                          HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;
        return ResponseEntity.status(status)
                .body(new ErrorResponseDTO(
                        Instant.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI(),
                        PossibleDuplicateExpenseException.CODE
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponseDTO> handleDataIntegrityViolation(DataIntegrityViolationException ex,
                                                                        HttpServletRequest request) {
        return buildApiError(HttpStatus.CONFLICT, "The request conflicts with an existing record", request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Object handleIllegalArgument(IllegalArgumentException ex, Model model, HttpServletRequest request) {
        if (isApiRequest(request)) {
            return buildApiError(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
        }
        model.addAttribute("errorMessage", ex.getMessage());
        return "error";
    }

    /**
     * A query parameter or path variable that cannot be converted to its declared type (#95), for example
     * {@code GET /api/categories?type=PROFIT} or {@code DELETE /api/categories/abc}. Without this handler it falls
     * through to {@link #handleAllExceptions} and becomes a 500. The rejected value is not echoed back; for enums
     * the accepted values are listed.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Object handleArgumentTypeMismatch(MethodArgumentTypeMismatchException ex, Model model,
                                             HttpServletRequest request) {
        String message = describeTypeMismatch(ex);
        if (isApiRequest(request)) {
            return buildApiError(HttpStatus.BAD_REQUEST, message, request);
        }
        model.addAttribute("errorMessage", message);
        return "error";
    }

    private String describeTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String message = "Invalid value for " + ex.getName();
        Class<?> requiredType = ex.getRequiredType();
        if (requiredType == null || !requiredType.isEnum()) {
            return message;
        }
        String acceptedValues = Arrays.stream(requiredType.getEnumConstants())
                .map(constant -> ((Enum<?>) constant).name())
                .collect(Collectors.joining(", "));
        return message + ": must be one of " + acceptedValues;
    }

    /** Too many sign-in or sign-up attempts (#13): 429, with {@code Retry-After} in seconds. */
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponseDTO> handleTooManyRequests(TooManyRequestsException ex,
                                                                  HttpServletRequest request) {
        ResponseEntity<ErrorResponseDTO> error = buildApiError(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), request);
        return ResponseEntity.status(error.getStatusCode())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(error.getBody());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleResourceNotFound(ResourceNotFoundException ex,
                                                                  HttpServletRequest request) {
        return buildApiError(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    public Object handleAllExceptions(Exception ex, Model model, HttpServletRequest request) {
        log.error("Unhandled exception in controller", ex);
        if (isApiRequest(request)) {
            return buildApiError(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error", request);
        }
        model.addAttribute("errorMessage", ex.getMessage());
        return "error"; // a Thymeleaf error page
    }

    private ResponseEntity<ErrorResponseDTO> buildApiError(HttpStatus status, String message, HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(new ErrorResponseDTO(
                        Instant.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        message,
                        request.getRequestURI()
                ));
    }

    private String formatFieldError(FieldError fieldError) {
        return fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }

    private boolean isApiRequest(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/");
    }
}
