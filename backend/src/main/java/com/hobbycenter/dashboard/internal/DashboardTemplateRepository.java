package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface DashboardTemplateRepository extends JpaRepository<DashboardTemplate, UUID> {

	Optional<DashboardTemplate> findByCode(String code);

	/** Las del sistema primero; luego por antigüedad. */
	@Query("select t from DashboardTemplate t order by case when t.code is null then 1 else 0 end, t.createdAt")
	List<DashboardTemplate> findAllOrdered();

}
