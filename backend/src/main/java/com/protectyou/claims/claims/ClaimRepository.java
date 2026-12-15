package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ClaimRepository extends JpaRepository<Claim, UUID> {
    long countByAssignedAdjuster(Adjuster adjuster);
}
