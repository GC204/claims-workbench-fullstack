package com.protectyou.claims.shared.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemDetails(
    String type,
    String title,
    int status,
    String detail,
    String instance,
    List<ProblemError> errors,
    String requestId
) {
    public record ProblemError(String field, String message) {
    }
}
