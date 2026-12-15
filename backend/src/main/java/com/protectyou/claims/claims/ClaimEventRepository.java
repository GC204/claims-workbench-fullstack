package com.protectyou.claims.claims;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {
    Page<ClaimEvent> findByClaimIdOrderByOccurredAtDesc(UUID claimId, Pageable pageable);
}
