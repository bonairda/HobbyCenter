package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Token de un solo uso enviado por email (verificación o reset). Solo se guarda el hash. */
@Entity
@Table(name = "email_tokens")
public class EmailToken {

	public enum Type {

		VERIFY_EMAIL, RESET_PASSWORD

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID userId;

	@Enumerated(EnumType.STRING)
	private Type type;

	private String tokenHash;

	private Instant expiresAt;

	private Instant usedAt;

	private Instant createdAt;

	protected EmailToken() {
	}

	public EmailToken(UUID userId, Type type, String tokenHash, Instant expiresAt, Instant now) {
		this.userId = userId;
		this.type = type;
		this.tokenHash = tokenHash;
		this.expiresAt = expiresAt;
		this.createdAt = now;
	}

	public boolean isUsable(Instant now) {
		return usedAt == null && expiresAt.isAfter(now);
	}

	public void markUsed(Instant now) {
		this.usedAt = now;
	}

	public UUID getUserId() {
		return userId;
	}

	public Type getType() {
		return type;
	}

}
