package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CategoryRepository extends JpaRepository<Category, UUID> {

	@Query("select c from Category c where c.deletedAt is null and c.hobbyId = :hobbyId order by c.sortOrder, c.slug")
	List<Category> findByHobby(@Param("hobbyId") UUID hobbyId);

	@Query("select c from Category c where c.deletedAt is null and c.id = :id")
	Optional<Category> findLive(@Param("id") UUID id);

	@Query("select count(c) > 0 from Category c where c.deletedAt is null and c.hobbyId = :hobbyId and c.slug = :slug and c.id <> :exclude")
	boolean slugTaken(@Param("hobbyId") UUID hobbyId, @Param("slug") String slug, @Param("exclude") UUID exclude);

	@Query("select count(c) > 0 from Category c where c.deletedAt is null and c.parentId = :id")
	boolean hasChildren(@Param("id") UUID id);

}
