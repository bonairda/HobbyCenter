package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Cuenta de usuario (agregado raíz de Identity). Email y username se guardan
 * normalizados en minúsculas.
 */
@Entity
@Table(name = "users")
@EntityListeners(AuditingEntityListener.class)
public class User {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(columnDefinition = "citext")
	private String email;

	@Column(columnDefinition = "citext")
	private String username;

	private String passwordHash;

	@Enumerated(EnumType.STRING)
	private UserStatus status;

	private Instant emailVerifiedAt;

	private Instant lastLoginAt;

	@ManyToMany(fetch = FetchType.EAGER)
	@JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"),
			inverseJoinColumns = @JoinColumn(name = "role_id"))
	private Set<Role> roles = new HashSet<>();

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	private Instant deletedAt;

	@Version
	private int version;

	protected User() {
	}

	public User(String email, String username, String passwordHash) {
		this.email = normalizeEmail(email);
		this.username = normalizeUsername(username);
		this.passwordHash = passwordHash;
		this.status = UserStatus.PENDING_VERIFICATION;
	}

	public static String normalizeEmail(String email) {
		return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
	}

	public static String normalizeUsername(String username) {
		return username == null ? null : username.trim().toLowerCase(Locale.ROOT);
	}

	public void verifyEmail(Instant now) {
		if (status == UserStatus.PENDING_VERIFICATION) {
			status = UserStatus.ACTIVE;
		}
		if (emailVerifiedAt == null) {
			emailVerifiedAt = now;
		}
	}

	public boolean canAuthenticate() {
		return status == UserStatus.ACTIVE;
	}

	public void recordLogin(Instant now) {
		this.lastLoginAt = now;
	}

	public void changePassword(String newHash) {
		this.passwordHash = newHash;
	}

	/** Quita la contraseña (al vincular Google a una cuenta sin verificar, ADR-046). */
	public void clearPassword() {
		this.passwordHash = null;
	}

	public void changeStatus(UserStatus newStatus) {
		this.status = newStatus;
	}

	public void markDeleted(Instant now) {
		this.status = UserStatus.DELETED;
		this.deletedAt = now;
	}

	/** Borrado RGPD definitivo: se eliminan los datos personales, se conserva el id. */
	public void anonymize() {
		String suffix = id.toString().replace("-", "");
		this.email = "deleted-" + suffix + "@invalid.hobbycenter";
		this.username = "deleted_" + suffix.substring(0, 20);
		this.passwordHash = null;
	}

	public Set<String> roleCodes() {
		return roles.stream().map(Role::getCode).collect(Collectors.toCollection(java.util.TreeSet::new));
	}

	public Set<String> permissionCodes() {
		return roles.stream()
			.flatMap(r -> r.getPermissions().stream())
			.map(Permission::getCode)
			.collect(Collectors.toCollection(java.util.TreeSet::new));
	}

	public boolean hasRole(String code) {
		return roles.stream().anyMatch(r -> r.getCode().equals(code));
	}

	public UUID getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getUsername() {
		return username;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public UserStatus getStatus() {
		return status;
	}

	public Instant getEmailVerifiedAt() {
		return emailVerifiedAt;
	}

	public Instant getLastLoginAt() {
		return lastLoginAt;
	}

	public Set<Role> getRoles() {
		return roles;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public int getVersion() {
		return version;
	}

}
