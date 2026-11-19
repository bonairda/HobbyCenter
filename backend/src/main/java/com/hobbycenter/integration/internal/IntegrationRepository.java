package com.hobbycenter.integration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface IntegrationRepository extends JpaRepository<Integration, UUID> {

	Optional<Integration> findByCode(String code);

	List<Integration> findAllByOrderByName();

}
