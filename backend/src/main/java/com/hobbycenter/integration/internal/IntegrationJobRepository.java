package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface IntegrationJobRepository extends JpaRepository<IntegrationJob, UUID> {

	List<IntegrationJob> findByIntegrationIdOrderByCreatedAtDesc(UUID integrationId, Pageable page);

	boolean existsByIntegrationIdAndTypeInAndStatusIn(UUID integrationId, Collection<IntegrationJob.Type> types,
			Collection<IntegrationJob.Status> statuses);

	@Query("select count(j) from IntegrationJob j where j.requestedBy = :userId and j.type = 'SINGLE' and j.createdAt > :since")
	long countSingleSince(@Param("userId") UUID userId, @Param("since") Instant since);

	/** Jobs que quedaron a medias por un reinicio. */
	@Modifying
	@org.springframework.transaction.annotation.Transactional
	@Query("update IntegrationJob j set j.status = 'FAILED', j.error = 'Interrupted (server restart or timeout)', j.finishedAt = :now where j.status in ('QUEUED', 'RUNNING') and j.createdAt < :before")
	int failInterrupted(@Param("now") Instant now, @Param("before") Instant before);

	/** Última sincronización incremental (programada o manual) de una integración. */
	@Query("select max(j.createdAt) from IntegrationJob j where j.integrationId = :id and j.type = 'INCREMENTAL'")
	Instant lastIncremental(@Param("id") UUID integrationId);

}
