package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ExternalReferenceRepository extends JpaRepository<ExternalReference, UUID> {

	Optional<ExternalReference> findByIntegrationIdAndExternalId(UUID integrationId, String externalId);

	List<ExternalReference> findByIntegrationIdAndExternalIdIn(UUID integrationId, Collection<String> externalIds);

	@Query("select r.externalId from ExternalReference r where r.integrationId = :integrationId order by r.externalId")
	List<String> externalIds(@Param("integrationId") UUID integrationId);

	/**
	 * Los que ya están importados con su imagen: una importación de todo no los vuelve a pedir. Una
	 * migración que añade un dato borra la huella (checksum) para que se pidan otra vez (ADR-138).
	 */
	@Query(value = "select external_id from external_references where integration_id = :integrationId and checksum is not null and media <> '{}'\\:\\:jsonb",
			nativeQuery = true)
	List<String> completeExternalIds(@Param("integrationId") UUID integrationId);

	/** Los que una migración dejó sin huella para volver a pedirlos (ADR-138) y aún no se han pedido. */
	@Query("select r.externalId from ExternalReference r where r.integrationId = :integrationId and r.checksum is null order by r.externalId")
	List<String> pendingExternalIds(@Param("integrationId") UUID integrationId);

	/** De esos items, los de la fuente que no se miran desde {@code before} (ADR-181). */
	@Query("select r.externalId from ExternalReference r where r.integrationId = :integrationId and r.itemId in :items and (r.lastSyncedAt is null or r.lastSyncedAt < :before) order by r.externalId")
	List<String> notSeenSince(@Param("integrationId") UUID integrationId, @Param("items") Collection<UUID> items,
			@Param("before") Instant before);

	@Transactional
	@Modifying
	@Query("update ExternalReference r set r.lastSyncedAt = :now where r.integrationId = :integrationId and r.externalId in :externalIds")
	void seen(@Param("integrationId") UUID integrationId, @Param("externalIds") Collection<String> externalIds,
			@Param("now") Instant now);

	/** Borra las huellas: la próxima sincronización lo vuelve a pedir todo. */
	@Transactional
	@Modifying
	@Query("update ExternalReference r set r.checksum = null where r.integrationId = :integrationId")
	void forget(@Param("integrationId") UUID integrationId);

	long countByIntegrationIdAndChecksumIsNull(UUID integrationId);

	List<ExternalReference> findByItemId(UUID itemId);

	long countByIntegrationId(UUID integrationId);

}
