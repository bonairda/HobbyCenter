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

	/** Hasta acabar la transacción, solo una petición crea el panel de inicio de esta persona. */
	@Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))) l", nativeQuery = true)
	Integer lock(@Param("key") String key);

	@Query("select count(d) from Dashboard d where d.deletedAt is null and d.userId = :userId")
	long countByUser(@Param("userId") UUID userId);

}
