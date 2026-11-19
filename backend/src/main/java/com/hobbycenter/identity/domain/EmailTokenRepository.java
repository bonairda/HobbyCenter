package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailTokenRepository extends JpaRepository<EmailToken, UUID> {

	Optional<EmailToken> findByTokenHashAndType(String tokenHash, EmailToken.Type type);

	@Modifying
	@Query("update EmailToken t set t.usedAt = :now where t.userId = :userId and t.type = :type and t.usedAt is null")
	int invalidateAll(@Param("userId") UUID userId, @Param("type") EmailToken.Type type, @Param("now") Instant now);

	@Modifying
	@Query("delete from EmailToken t where t.expiresAt < :before")
	int deleteExpired(@Param("before") Instant before);

}
