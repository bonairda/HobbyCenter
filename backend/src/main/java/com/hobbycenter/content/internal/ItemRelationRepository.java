package com.hobbycenter.content.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ItemRelationRepository extends JpaRepository<ItemRelation, UUID> {

	@Query("select r from ItemRelation r where r.sourceItemId = :id or r.targetItemId = :id order by r.type, r.sortOrder")
	List<ItemRelation> findForItem(@Param("id") UUID itemId);

	@Query("select count(r) > 0 from ItemRelation r where r.sourceItemId = :source and r.targetItemId = :target and r.type = :type")
	boolean exists(@Param("source") UUID source, @Param("target") UUID target, @Param("type") ItemRelation.Type type);

}
