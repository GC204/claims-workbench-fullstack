package com.protectyou.claims.shared.exception;

import com.protectyou.claims.shared.enums.ClaimStatus;

import java.util.List;

public class IllegalTransitionException extends RuntimeException {
    private final List<ClaimStatus> allowedTransitions;

    public IllegalTransitionException(String message) {
        super(message);
        this.allowedTransitions = List.of();
    }

    public IllegalTransitionException(String message, List<ClaimStatus> allowedTransitions) {
        super(message);
        this.allowedTransitions = List.copyOf(allowedTransitions);
    }

    public List<ClaimStatus> getAllowedTransitions() {
        return allowedTransitions;
    }
}
