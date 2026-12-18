package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserListRepository extends JpaRepository<UserList, UUID> {

	@Query("select l from UserList l where l.deletedAt is null and l.id = :id")
	Optional<UserList> findLive(@Param("id") UUID id);

	@Query("select l from UserList l where l.deletedAt is null and l.userId = :userId order by l.updatedAt desc")
	List<UserList> findByUser(@Param("userId") UUID userId);

	@Query("select l from UserList l where l.deletedAt is null and l.id in :ids order by l.updatedAt desc")
	List<UserList> findLiveByIds(@Param("ids") java.util.Collection<UUID> ids);

	@Query("select count(l) from UserList l where l.deletedAt is null and l.userId = :userId")
	long countByUser(@Param("userId") UUID userId);

}
