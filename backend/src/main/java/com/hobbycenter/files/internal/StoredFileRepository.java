package com.hobbycenter.files.internal;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface StoredFileRepository extends JpaRepository<StoredFileEntity, UUID> {

	@Query("select f from StoredFileEntity f where f.deletedAt is null and f.id = :id")
	Optional<StoredFileEntity> findLive(@Param("id") UUID id);

	@Query("select coalesce(sum(f.sizeBytes), 0) from StoredFileEntity f where f.deletedAt is null and f.ownerId = :owner")
	long usedBytes(@Param("owner") UUID owner);

	@Query("select count(f) from StoredFileEntity f where f.ownerId = :owner and f.createdAt > :since")
	long uploadsSince(@Param("owner") UUID owner, @Param("since") java.time.Instant since);

}
