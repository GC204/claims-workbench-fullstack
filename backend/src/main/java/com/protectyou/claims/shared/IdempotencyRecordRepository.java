package com.protectyou.claims.shared;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {
    Optional<IdempotencyRecord> findByAdjusterIdAndKeyAndEndpoint(UUID adjusterId, String key, String endpoint);
}
