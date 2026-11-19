package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserItemRepository extends JpaRepository<UserItem, UUID> {

	@Query("select u from UserItem u where u.deletedAt is null and u.userId = :userId and u.itemId = :itemId")
	Optional<UserItem> find(@Param("userId") UUID userId, @Param("itemId") UUID itemId);

	@Query("select u from UserItem u where u.deletedAt is null and u.userId = :userId order by u.updatedAt desc")
	List<UserItem> findByUser(@Param("userId") UUID userId);

	@Query("select u from UserItem u where u.deletedAt is null and u.userId = :userId and u.hobbyId = :hobbyId order by u.updatedAt desc")
	List<UserItem> findByUserAndHobby(@Param("userId") UUID userId, @Param("hobbyId") UUID hobbyId);

	@Query("select count(u) from UserItem u where u.deletedAt is null and u.userId = :userId and u.inCollection = true")
	long countInCollection(@Param("userId") UUID userId);

	@Query("select u from UserItem u where u.deletedAt is null and u.itemId = :itemId")
	List<UserItem> findByItem(@Param("itemId") UUID itemId);

}
