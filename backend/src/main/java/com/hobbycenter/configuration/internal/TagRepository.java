package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface TagRepository extends JpaRepository<Tag, UUID> {

	@Query("select t from Tag t where t.hobbyId = :hobbyId order by t.slug")
	List<Tag> findByHobby(@Param("hobbyId") UUID hobbyId);

	@Query("select t from Tag t where t.hobbyId = :hobbyId or t.hobbyId is null order by t.slug")
	List<Tag> findByHobbyOrGlobal(@Param("hobbyId") UUID hobbyId);

	@Query("select count(t) > 0 from Tag t where t.hobbyId = :hobbyId and t.slug = :slug")
	boolean slugTaken(@Param("hobbyId") UUID hobbyId, @Param("slug") String slug);

}
