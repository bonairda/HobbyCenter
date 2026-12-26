package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :familyId and t.revokedAt is null")
	int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
	int revokeAllOfUser(@Param("userId") UUID userId, @Param("now") Instant now);

	@Modifying
	@Query("update RefreshToken t set t.mfa = true where t.userId = :userId and t.familyId = :familyId and t.revokedAt is null")
	int markMfa(@Param("userId") UUID userId, @Param("familyId") UUID familyId);

	/** Cierra todas las sesiones de la persona salvo {@code keep}. */
	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.familyId <> :keep and t.revokedAt is null")
	int revokeAllOfUserExcept(@Param("userId") UUID userId, @Param("keep") UUID keep, @Param("now") Instant now);

	/** Cierra las sesiones que esa persona dejó abiertas en ese dispositivo. */
	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.deviceId = :device and t.revokedAt is null")
	int revokeOfDevice(@Param("userId") UUID userId, @Param("device") UUID device, @Param("now") Instant now);

	@Modifying
	@Query("delete from RefreshToken t where t.expiresAt < :before")
	int deleteExpired(@Param("before") Instant before);

}
