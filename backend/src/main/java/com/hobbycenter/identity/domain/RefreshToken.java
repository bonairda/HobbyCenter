package com.hobbycenter.identity.domain;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Refresh token rotativo. Solo se guarda el hash. Todos los tokens de una sesión
 * comparten {@code familyId}: reutilizar uno ya rotado revoca la familia.
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID userId;

	private String tokenHash;

	private UUID familyId;

	private Instant expiresAt;

	private Instant revokedAt;

	private UUID replacedBy;

	private String userAgent;

	@JdbcTypeCode(SqlTypes.INET)
	private InetAddress ip;

	private Instant createdAt;

	/** La sesión se abrió con el segundo paso (ADR-093); se hereda al rotar. */
	private boolean mfa;

	private UUID deviceId;

	protected RefreshToken() {
	}

	public RefreshToken(UUID userId, String tokenHash, UUID familyId, Instant expiresAt, String userAgent,
			InetAddress ip, Instant now) {
		this.userId = userId;
		this.tokenHash = tokenHash;
		this.familyId = familyId;
		this.expiresAt = expiresAt;
		this.userAgent = userAgent;
		this.ip = ip;
		this.createdAt = now;
	}

	public RefreshToken withSession(boolean mfa, UUID deviceId) {
		this.mfa = mfa;
		this.deviceId = deviceId;
		return this;
	}

	public boolean isMfa() {
		return mfa;
	}

	public UUID getDeviceId() {
		return deviceId;
	}

	public boolean isActive(Instant now) {
		return revokedAt == null && expiresAt.isAfter(now);
	}

	public void revoke(Instant now, UUID replacedBy) {
		if (revokedAt == null) {
			revokedAt = now;
			this.replacedBy = replacedBy;
		}
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public UUID getFamilyId() {
		return familyId;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

}
