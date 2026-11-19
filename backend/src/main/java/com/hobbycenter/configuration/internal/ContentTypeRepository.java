package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ContentTypeRepository extends JpaRepository<ContentType, UUID> {

	@Query("select c from ContentType c where c.deletedAt is null and c.hobbyId = :hobbyId order by c.sortOrder, c.code")
	List<ContentType> findByHobby(@Param("hobbyId") UUID hobbyId);

	@Query("select c from ContentType c where c.deletedAt is null and c.id = :id")
	Optional<ContentType> findLive(@Param("id") UUID id);

	@Query("select count(c) > 0 from ContentType c where c.deletedAt is null and c.hobbyId = :hobbyId and c.code = :code")
	boolean codeTaken(@Param("hobbyId") UUID hobbyId, @Param("code") String code);

	@Query("select count(c) > 0 from ContentType c where c.deletedAt is null and c.hobbyId = :hobbyId and c.currentSchemaId is not null")
	boolean hasPublishedType(@Param("hobbyId") UUID hobbyId);

}
