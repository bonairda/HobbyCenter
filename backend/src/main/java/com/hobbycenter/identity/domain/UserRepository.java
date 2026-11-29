package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

	/**
	 * Apunta el último inicio de sesión sin pasar por la versión de la fila: dos inicios de sesión a
	 * la vez de la misma cuenta (dos pestañas, la app y la web) no deben chocar.
	 */
	@org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
	@Query("update User u set u.lastLoginAt = :now where u.id = :id")
	int recordLogin(@Param("id") UUID id, @Param("now") Instant now);

	@Query("select u from User u where u.email = :email and u.deletedAt is null")
	Optional<User> findActiveByEmail(@Param("email") String email);

	@Query("select u from User u where u.username = :username and u.deletedAt is null")
	Optional<User> findActiveByUsername(@Param("username") String username);

	@Query("select count(u) > 0 from User u where u.email = :email and u.deletedAt is null")
	boolean emailTaken(@Param("email") String email);

	@Query("select count(u) > 0 from User u where u.username = :username and u.deletedAt is null")
	boolean usernameTaken(@Param("username") String username);

	@Query("select u from User u where u.status = com.hobbycenter.identity.domain.UserStatus.DELETED and u.deletedAt < :before and u.passwordHash is not null")
	List<User> findDeletedPendingAnonymization(@Param("before") Instant before);

	@Query("select u from User u where u.email in :emails and u.deletedAt is null")
	List<User> findActiveByEmails(@Param("emails") List<String> emails);

}
