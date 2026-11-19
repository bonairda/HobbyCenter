package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DashboardRepository extends JpaRepository<Dashboard, UUID> {

	@Query("select d from Dashboard d where d.deletedAt is null and d.id = :id")
	Optional<Dashboard> findLive(@Param("id") UUID id);

	/** El de por defecto primero; luego por antigüedad. */
	@Query("select d from Dashboard d where d.deletedAt is null and d.userId = :userId order by d.defaultDashboard desc, d.createdAt")
	List<Dashboard> findByUser(@Param("userId") UUID userId);

	@Query("select count(d) from Dashboard d where d.deletedAt is null and d.userId = :userId")
	long countByUser(@Param("userId") UUID userId);

}
