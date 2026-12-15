package com.protectyou.claims.comms;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RepairerMessageRepository extends JpaRepository<RepairerMessage, UUID> {
}
