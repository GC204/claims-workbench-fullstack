package com.protectyou.claims.claims;

import org.springframework.data.jpa.repository.JpaRepository;

import com.protectyou.claims.shared.enums.PaymentStatus;

import java.util.List;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByClaimId(UUID claimId);
    boolean existsByClaimIdAndStatus(UUID claimId, PaymentStatus status);
}
