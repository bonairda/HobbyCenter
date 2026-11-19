package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {

	@Query("select m from MenuItem m order by m.scope, m.sortOrder")
	List<MenuItem> findAllOrdered();

	@Query("select m from MenuItem m where m.visible = true order by m.scope, m.sortOrder")
	List<MenuItem> findVisible();

	@Query("select count(m) > 0 from MenuItem m where m.parentId = :id")
	boolean hasChildren(@Param("id") UUID id);

}
