package com.protectyou.claims.claims;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {
}
