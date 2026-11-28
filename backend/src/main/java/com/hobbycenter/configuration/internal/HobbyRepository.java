package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.QueryHint;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

interface HobbyRepository extends JpaRepository<Hobby, UUID> {

	@Query("select h from Hobby h where h.deletedAt is null order by h.sortOrder, h.slug")
	List<Hobby> findAllLive();

	/**
	 * Solo lectura: lo usa el catálogo público, a menudo dentro de transacciones de escritura de
	 * otros módulos; así Hibernate no revisa estas entidades al guardar ni las reescribe (sus campos
	 * JSON parecían cambiados y chocaban versiones con escrituras concurrentes).
	 */
	@QueryHints(@QueryHint(name = "org.hibernate.readOnly", value = "true"))
	@Query("select h from Hobby h where h.deletedAt is null and h.status = com.hobbycenter.configuration.internal.Hobby.Status.ACTIVE order by h.sortOrder, h.slug")
	List<Hobby> findPublished();

	@Query("select h from Hobby h where h.deletedAt is null and h.slug = :slug")
	Optional<Hobby> findBySlug(@Param("slug") String slug);

	@Query("select h from Hobby h where h.deletedAt is null and h.id = :id")
	Optional<Hobby> findLive(@Param("id") UUID id);

}
