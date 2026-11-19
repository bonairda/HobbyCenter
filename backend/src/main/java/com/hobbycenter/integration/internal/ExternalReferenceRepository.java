package com.hobbycenter.integration.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ExternalReferenceRepository extends JpaRepository<ExternalReference, UUID> {

	Optional<ExternalReference> findByIntegrationIdAndExternalId(UUID integrationId, String externalId);

	List<ExternalReference> findByIntegrationIdAndExternalIdIn(UUID integrationId, Collection<String> externalIds);

	@Query("select r.externalId from ExternalReference r where r.integrationId = :integrationId order by r.externalId")
	List<String> externalIds(@Param("integrationId") UUID integrationId);

	long countByIntegrationId(UUID integrationId);

}
