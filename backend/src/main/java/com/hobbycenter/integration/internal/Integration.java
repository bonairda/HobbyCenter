package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Conector configurado (IGDB…): credenciales cifradas, mapeo y programación. */
@Entity
@Table(name = "integrations")
@EntityListeners(AuditingEntityListener.class)
class Integration {

	@Id
	private UUID id;

	private String code;

	private String name;

	private UUID hobbyId;

	private UUID targetContentTypeId;

	private byte[] credentialsEncrypted;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> mapping = new HashMap<>();

	private boolean active;

	private String scheduleCron;

	private Instant lastSyncAt;

	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@LastModifiedBy
	private UUID updatedBy;

	@Version
	private int version;

	protected Integration() {
	}

	UUID getId() {
		return id;
	}

	String getCode() {
		return code;
	}

	String getName() {
		return name;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	UUID getTargetContentTypeId() {
		return targetContentTypeId;
	}

	byte[] getCredentialsEncrypted() {
		return credentialsEncrypted;
	}

	boolean hasCredentials() {
		return credentialsEncrypted != null && credentialsEncrypted.length > 0;
	}

	Map<String, Object> getMapping() {
		return mapping;
	}

	boolean isActive() {
		return active;
	}

	String getScheduleCron() {
		return scheduleCron;
	}

	Instant getLastSyncAt() {
		return lastSyncAt;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

	int getVersion() {
		return version;
	}

	void configure(boolean active, String scheduleCron, Map<String, Object> mapping) {
		this.active = active;
		this.scheduleCron = scheduleCron;
		if (mapping != null) {
			this.mapping = new HashMap<>(mapping);
		}
	}

	void setCredentials(byte[] encrypted) {
		this.credentialsEncrypted = encrypted;
	}

	void synced(Instant at) {
		this.lastSyncAt = at;
	}

}
