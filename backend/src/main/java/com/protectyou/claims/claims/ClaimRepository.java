package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.UUID;

public interface ClaimRepository extends JpaRepository<Claim, UUID> {
    long countByAssignedAdjuster(Adjuster adjuster);

    @Modifying(flushAutomatically = true)
    @Query(
        value = "UPDATE claim SET version = version + 1 "
            + "WHERE id = :claimId AND version = :expectedVersion",
        nativeQuery = true
    )
    int incrementVersionIfCurrent(
        @Param("claimId") UUID claimId,
        @Param("expectedVersion") long expectedVersion
    );

    @Modifying(flushAutomatically = true)
    @Query(
        value = "UPDATE claim SET reserve_amount = :reserveAmount, version = version + 1 "
            + "WHERE id = :claimId AND version = :expectedVersion",
        nativeQuery = true
    )
    int updateReserveAndIncrementVersion(
        @Param("claimId") UUID claimId,
        @Param("expectedVersion") long expectedVersion,
        @Param("reserveAmount") BigDecimal reserveAmount
    );
}
