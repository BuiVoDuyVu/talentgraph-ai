package com.talentgraph.ai.shared.api;

import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiErrorResponse> domain(ApiException error, HttpServletRequest request) {
        var code = error.code();
        return response(
            request,
            code.status(),
            code,
            error.retryAfterSeconds(),
            error.fieldErrors(),
            error.publicMessage()
        );
    }

    @ExceptionHandler(
        {
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
        }
    )
    ResponseEntity<ApiErrorResponse> malformed(HttpServletRequest request) {
        return simple(request, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> validation(
        MethodArgumentNotValidException error,
        HttpServletRequest request
    ) {
        var details = error
            .getBindingResult()
            .getFieldErrors()
            .stream()
            .map(field -> detail(field.getField().split("\\[", 2)[0]))
            .distinct()
            .toList();
        return response(request, 422, ApiErrorCode.INVALID_VALUE, null, details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiErrorResponse> constraint(
        ConstraintViolationException error,
        HttpServletRequest request
    ) {
        var details = error
            .getConstraintViolations()
            .stream()
            .map(violation -> {
                String field = StreamSupport.stream(violation.getPropertyPath().spliterator(), false)
                    .filter(
                        node ->
                            node.getKind() == ElementKind.PROPERTY || node.getKind() == ElementKind.PARAMETER
                    )
                    .map(node -> node.getName())
                    .reduce((first, last) -> last)
                    .orElse("request");
                return detail(field);
            })
            .distinct()
            .toList();
        return response(request, 422, ApiErrorCode.INVALID_VALUE, null, details);
    }

    private FieldErrorDetail detail(String name) {
        return new FieldErrorDetail(
            name.matches("[A-Za-z_][A-Za-z0-9_.]*") ? name : "request",
            "INVALID_VALUE"
        );
    }

    @ExceptionHandler({ NoResourceFoundException.class, NoHandlerFoundException.class })
    ResponseEntity<ApiErrorResponse> missing(HttpServletRequest request) {
        return simple(request, ApiErrorCode.NOT_FOUND);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> unsupported(HttpServletRequest request) {
        return simple(request, ApiErrorCode.UNSUPPORTED_MEDIA);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiErrorResponse> oversized(HttpServletRequest request) {
        return simple(request, ApiErrorCode.OVERSIZED);
    }

    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    ResponseEntity<ApiErrorResponse> multipartError(
        org.springframework.web.multipart.MultipartException error,
        HttpServletRequest request
    ) {
        Throwable cause = error;
        while (cause != null) {
            if (
                cause instanceof MaxUploadSizeExceededException ||
                (cause instanceof IllegalStateException &&
                    cause.getMessage() != null &&
                    cause.getMessage().toLowerCase(java.util.Locale.ROOT).contains("size"))
            ) {
                return simple(request, ApiErrorCode.OVERSIZED);
            }
            cause = cause.getCause();
        }
        return simple(request, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> method(HttpServletRequest request) {
        return response(request, 405, ApiErrorCode.INVALID_REQUEST, null, List.of());
    }

    @ExceptionHandler(
        {
            org.springframework.dao.DataAccessException.class,
            org.springframework.transaction.TransactionException.class,
        }
    )
    ResponseEntity<ApiErrorResponse> unavailable(HttpServletRequest request) {
        return response(request, 503, ApiErrorCode.TEMPORARILY_UNAVAILABLE, 5, List.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> unexpected(HttpServletRequest request) {
        return response(request, 500, ApiErrorCode.TEMPORARILY_UNAVAILABLE, null, List.of());
    }

    private ResponseEntity<ApiErrorResponse> simple(HttpServletRequest request, ApiErrorCode code) {
        return response(request, code.status(), code, null, List.of());
    }

    private ResponseEntity<ApiErrorResponse> response(
        HttpServletRequest request,
        int status,
        ApiErrorCode code,
        Integer retryAfter,
        List<FieldErrorDetail> details
    ) {
        return response(request, status, code, retryAfter, details, null);
    }

    private ResponseEntity<ApiErrorResponse> response(
        HttpServletRequest request,
        int status,
        ApiErrorCode code,
        Integer retryAfter,
        List<FieldErrorDetail> details,
        String publicMessage
    ) {
        Object template = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = template instanceof String pattern ? pattern : "/api/v1";
        var builder = ResponseEntity.status(status)
            .contentType(MediaType.APPLICATION_JSON)
            .cacheControl(CacheControl.noStore());
        if (retryAfter != null) {
            builder.header(HttpHeaders.RETRY_AFTER, retryAfter.toString());
        }
        String defaultMessage = status == 500
            ? "Unexpected server error"
            : HttpStatus.valueOf(status).getReasonPhrase();
        String message = publicMessage == null ? defaultMessage : publicMessage;
        return builder.body(
            new ApiErrorResponse(
                status,
                code,
                message,
                (UUID) request.getAttribute(CorrelationIdFilter.ATTRIBUTE),
                clock.instant(),
                path,
                status == 429 || status == 503,
                details
            )
        );
    }
}
