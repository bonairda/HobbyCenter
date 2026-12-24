package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface IntegrationRepository extends JpaRepository<Integration, UUID> {

	Optional<Integration> findByCode(String code);

	List<Integration> findAllByOrderByName();

	/** En una sola orden: un trabajo que acaba no choca con quien guarda la fuente a la vez (ADR-111). */
	@Modifying
	@Transactional
	@Query("update Integration i set i.lastSyncAt = :at, i.version = i.version + 1 where i.id = :id")
	void markSynced(@Param("id") UUID id, @Param("at") Instant at);

}
