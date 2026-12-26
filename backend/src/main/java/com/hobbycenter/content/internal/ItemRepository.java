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

	/** Lo justo para enseñar una ficha en una lista: sin cargar la entidad entera, que es lo caro (ADR-342). */
	@Query("""
			select new com.hobbycenter.content.internal.ItemRow(i.id, i.hobbyId, i.contentTypeId, i.title, i.titleI18n,
			  i.slug, i.coverFileId, i.releaseDate, i.attributes, i.status, i.mergedIntoId)
			from Item i where i.deletedAt is null and i.id in :ids
			""")
	List<ItemRow> findRows(@Param("ids") Collection<UUID> ids);

	@Query("select count(i) from Item i where i.createdBy = :userId and i.origin = 'USER' and i.createdAt > :since")
	long countProposalsSince(@Param("userId") UUID userId, @Param("since") Instant since);

	@Query("select i.slug from Item i where i.deletedAt is null and i.contentTypeId = :typeId and (i.slug = :slug or i.slug like concat(:slug, '-%'))")
	List<String> similarSlugs(@Param("typeId") UUID typeId, @Param("slug") String slug);

}
