package com.protectyou.claims.shared;

import com.protectyou.claims.shared.dto.ProblemDetails;
import com.protectyou.claims.shared.exception.CurrentAdjusterException;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.IllegalTransitionException;
import com.protectyou.claims.shared.exception.VersionConflictException;
import com.protectyou.claims.shared.exception.ForbiddenException;
import com.protectyou.claims.shared.exception.NotFoundException;
import com.protectyou.claims.shared.exception.BadRequestException;
import com.protectyou.claims.shared.exception.ConcurrentIdempotencyException;
import com.protectyou.claims.shared.exception.PaymentConflictException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class ProblemDetailsAdvice {
    private final JdbcTemplate jdbcTemplate;

    public ProblemDetailsAdvice(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @ExceptionHandler(CurrentAdjusterException.class)
    public ResponseEntity<ProblemDetails> handleCurrentAdjuster(
        CurrentAdjusterException exception,
        HttpServletRequest request
    ) {
        return problem(
            HttpStatus.UNAUTHORIZED,
            "Adjuster authentication required",
            exception.getMessage(),
            request,
            null
        );
    }

    @ExceptionHandler(DomainRuleException.class)
    public ResponseEntity<ProblemDetails> handleDomainRule(
        DomainRuleException exception,
        HttpServletRequest request
    ) {
        return problem(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "Domain rule violation",
            exception.getMessage(),
            request,
            null
        );
    }

    @ExceptionHandler(IllegalTransitionException.class)
    public ResponseEntity<ProblemDetails> handleIllegalTransition(
        IllegalTransitionException exception,
        HttpServletRequest request
    ) {
        ProblemDetails details = new ProblemDetails(
            "https://protectyou.example/problems/conflict",
            "Illegal claim transition",
            409,
            exception.getMessage(),
            request.getRequestURI(),
            null,
            requestId(request),
            exception.getAllowedTransitions(),
            null
        );
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .contentType(MediaType.parseMediaType("application/problem+json"))
            .body(details);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ProblemDetails> handleForbidden(
        ForbiddenException exception,
        HttpServletRequest request
    ) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", exception.getMessage(), request, null);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ProblemDetails> handleNotFound(
        NotFoundException exception,
        HttpServletRequest request
    ) {
        return problem(HttpStatus.NOT_FOUND, "Not found", exception.getMessage(), request, null);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ProblemDetails> handleBadRequest(
        BadRequestException exception,
        HttpServletRequest request
    ) {
        ProblemDetails details = new ProblemDetails(
            "https://protectyou.example/problems/400",
            "Bad request",
            400,
            exception.getMessage(),
            request.getRequestURI(),
            exception.getErrors().isEmpty() ? null : exception.getErrors(),
            requestId(request),
            null,
            null
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.parseMediaType("application/problem+json"))
            .body(details);
    }

    @ExceptionHandler(ConcurrentIdempotencyException.class)
    public ResponseEntity<ProblemDetails> handleConcurrentIdempotency(
        ConcurrentIdempotencyException exception,
        HttpServletRequest request
    ) {
        return problem(HttpStatus.CONFLICT, "Concurrent idempotency key", exception.getMessage(), request, null);
    }

    @ExceptionHandler(PaymentConflictException.class)
    public ResponseEntity<ProblemDetails> handlePaymentConflict(
        PaymentConflictException exception,
        HttpServletRequest request
    ) {
        return problem(HttpStatus.CONFLICT, "Payment conflict", exception.getMessage(), request, null);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetails> handleObjectOptimisticLock(
        ObjectOptimisticLockingFailureException exception,
        HttpServletRequest request
    ) {
        Long currentVersion = null;
        Object identifier = exception.getIdentifier();
        if (identifier instanceof java.util.UUID claimId) {
            try {
                currentVersion = jdbcTemplate.queryForObject(
                    "select version from claim where id = ?",
                    Long.class,
                    claimId
                );
            } catch (RuntimeException ignored) {
                currentVersion = null;
            }
        }
        ProblemDetails details = new ProblemDetails(
            "https://protectyou.example/problems/version-conflict",
            "Precondition failed",
            412,
            "Claim version conflict",
            request.getRequestURI(),
            null,
            requestId(request),
            null,
            currentVersion
        );
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED)
            .contentType(MediaType.parseMediaType("application/problem+json"))
            .body(details);
    }

    @ExceptionHandler(VersionConflictException.class)
    public ResponseEntity<ProblemDetails> handleVersionConflict(
        VersionConflictException exception,
        HttpServletRequest request
    ) {
        ProblemDetails details = new ProblemDetails(
            "https://protectyou.example/problems/version-conflict",
            "Precondition failed",
            412,
            "Claim version conflict",
            request.getRequestURI(),
            null,
            requestId(request),
            null,
            exception.getCurrentVersion()
        );
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED)
            .contentType(MediaType.parseMediaType("application/problem+json"))
            .body(details);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetails> handleValidation(
        MethodArgumentNotValidException exception,
        HttpServletRequest request
    ) {
        List<ProblemDetails.ProblemError> errors = exception.getBindingResult().getFieldErrors().stream()
            .map(error -> new ProblemDetails.ProblemError(error.getField(), error.getDefaultMessage()))
            .toList();
        return problem(
            HttpStatus.BAD_REQUEST,
            "Validation failed",
            "One or more fields are invalid",
            request,
            errors
        );
    }

    private ResponseEntity<ProblemDetails> problem(
        HttpStatus status,
        String title,
        String detail,
        HttpServletRequest request,
        List<ProblemDetails.ProblemError> errors
    ) {
        ProblemDetails details = new ProblemDetails(
            "https://protectyou.example/problems/" + status.value(),
            title,
            status.value(),
            detail,
            request.getRequestURI(),
            errors,
            requestId(request)
        );
        return ResponseEntity.status(status)
            .contentType(MediaType.parseMediaType("application/problem+json"))
            .body(details);
    }

    private String requestId(HttpServletRequest request) {
        String requestId = request.getHeader("X-Request-Id");
        return requestId == null || requestId.isBlank()
            ? UUID.randomUUID().toString()
            : requestId;
    }
}
