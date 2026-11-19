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
	@Query("update IntegrationJob j set j.status = 'FAILED', j.error = 'Interrupted by a server restart', j.finishedAt = :now where j.status in ('QUEUED', 'RUNNING')")
	int failInterrupted(@Param("now") Instant now);

}
