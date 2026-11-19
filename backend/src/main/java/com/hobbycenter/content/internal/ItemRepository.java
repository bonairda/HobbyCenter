package com.hobbycenter.content.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ItemRepository extends JpaRepository<Item, UUID>, JpaSpecificationExecutor<Item> {

	@Query("select i from Item i where i.deletedAt is null and i.id = :id")
	Optional<Item> findLive(@Param("id") UUID id);

	@Query("select i from Item i where i.deletedAt is null and i.id in :ids")
	List<Item> findLive(@Param("ids") Collection<UUID> ids);

	@Query("select count(i) from Item i where i.createdBy = :userId and i.origin = 'USER' and i.createdAt > :since")
	long countProposalsSince(@Param("userId") UUID userId, @Param("since") Instant since);

	@Query("select i.slug from Item i where i.deletedAt is null and i.contentTypeId = :typeId and (i.slug = :slug or i.slug like concat(:slug, '-%'))")
	List<String> similarSlugs(@Param("typeId") UUID typeId, @Param("slug") String slug);

}
