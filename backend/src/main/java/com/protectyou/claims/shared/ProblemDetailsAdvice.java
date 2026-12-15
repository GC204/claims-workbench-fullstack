package com.protectyou.claims.shared;

import com.protectyou.claims.shared.dto.ProblemDetails;
import com.protectyou.claims.shared.exception.CurrentAdjusterException;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.IllegalTransitionException;
import com.protectyou.claims.shared.exception.VersionConflictException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class ProblemDetailsAdvice {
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
        return problem(
            HttpStatus.CONFLICT,
            "Illegal claim transition",
            exception.getMessage(),
            request,
            null
        );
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
            requestId(request)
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
