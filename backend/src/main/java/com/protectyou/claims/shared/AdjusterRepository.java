package com.protectyou.claims.shared;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AdjusterRepository extends JpaRepository<Adjuster, UUID> {
}
