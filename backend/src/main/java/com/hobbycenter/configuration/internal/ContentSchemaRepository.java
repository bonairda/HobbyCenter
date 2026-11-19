package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ContentSchemaRepository extends JpaRepository<ContentSchema, UUID> {

	@Query("select s from ContentSchema s where s.contentTypeId = :typeId order by s.schemaVersion desc")
	List<ContentSchema> findByType(@Param("typeId") UUID typeId);

	@Query("select coalesce(max(s.schemaVersion), 0) from ContentSchema s where s.contentTypeId = :typeId")
	int maxVersion(@Param("typeId") UUID typeId);

	@Query("select s from ContentSchema s where s.contentTypeId = :typeId and s.status = com.hobbycenter.configuration.internal.ContentSchema.Status.DRAFT")
	Optional<ContentSchema> findDraft(@Param("typeId") UUID typeId);

	@Query("select s from ContentSchema s where s.contentTypeId = :typeId and s.status = com.hobbycenter.configuration.internal.ContentSchema.Status.PUBLISHED")
	Optional<ContentSchema> findPublished(@Param("typeId") UUID typeId);

}
