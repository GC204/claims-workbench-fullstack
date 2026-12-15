package com.protectyou.claims.shared.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.protectyou.claims.shared.enums.ClaimStatus;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemDetails(
    String type,
    String title,
    int status,
    String detail,
    String instance,
    List<ProblemError> errors,
    @JsonProperty("request_id") String requestId,
    @JsonProperty("allowed_transitions") List<ClaimStatus> allowedTransitions,
    @JsonProperty("current_version") Long currentVersion
) {
    public ProblemDetails(
        String type,
        String title,
        int status,
        String detail,
        String instance,
        List<ProblemError> errors,
        String requestId
    ) {
        this(type, title, status, detail, instance, errors, requestId, null, null);
    }

    public record ProblemError(String field, String message) {
    }
}
