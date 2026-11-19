package com.hobbycenter.files.internal;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface StoredFileRepository extends JpaRepository<StoredFileEntity, UUID> {

	@Query("select f from StoredFileEntity f where f.deletedAt is null and f.id = :id")
	Optional<StoredFileEntity> findLive(@Param("id") UUID id);

}
