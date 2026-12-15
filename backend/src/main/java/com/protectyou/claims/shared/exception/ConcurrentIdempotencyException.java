package com.protectyou.claims.shared.exception;

public class ConcurrentIdempotencyException extends RuntimeException {
    public ConcurrentIdempotencyException() {
        super("A request with the same Idempotency-Key is in progress");
    }
}
