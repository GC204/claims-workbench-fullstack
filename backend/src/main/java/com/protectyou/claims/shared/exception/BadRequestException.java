package com.protectyou.claims.shared.exception;

import com.protectyou.claims.shared.dto.ProblemDetails;

import java.util.List;

public class BadRequestException extends RuntimeException {
    private final List<ProblemDetails.ProblemError> errors;

    public BadRequestException(String message) {
        super(message);
        this.errors = List.of();
    }

    public BadRequestException(String message, List<ProblemDetails.ProblemError> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public List<ProblemDetails.ProblemError> getErrors() {
        return errors;
    }
}
