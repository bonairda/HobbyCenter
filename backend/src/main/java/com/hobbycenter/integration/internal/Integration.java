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

	/** Conector que la atiende: el del código (IGDB…) o GENERIC_REST para las APIs configuradas. */
	private String connector;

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

	/** Integración nueva configurada desde administración (conector genérico, inactiva). */
	Integration(String code, String name, UUID hobbyId, UUID targetContentTypeId, String connector,
			Map<String, Object> mapping) {
		this.id = com.hobbycenter.shared.Ids.newId();
		this.code = code;
		this.name = name;
		this.hobbyId = hobbyId;
		this.targetContentTypeId = targetContentTypeId;
		this.connector = connector;
		this.mapping = new HashMap<>(mapping);
		this.createdAt = Instant.now();
	}

	String getConnector() {
		return connector == null ? code : connector;
	}

	void rename(String name) {
		this.name = name;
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
