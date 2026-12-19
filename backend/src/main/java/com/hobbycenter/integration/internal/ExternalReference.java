package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Vínculo item ↔ id externo, con la huella de los datos y las imágenes ya descargadas. */
@Entity
@Table(name = "external_references")
class ExternalReference {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID itemId;

	private UUID integrationId;

	private String externalId;

	private String externalUrl;

	private Instant externalUpdatedAt;

	private Instant lastSyncedAt;

	private String checksum;

	/** URL de imagen externa → id del fichero guardado. */
	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> media = new HashMap<>();

	protected ExternalReference() {
	}

	ExternalReference(UUID integrationId, String externalId, UUID itemId) {
		this.integrationId = integrationId;
		this.externalId = externalId;
		this.itemId = itemId;
	}

	void synced(String url, Instant externalUpdatedAt, String checksum, Map<String, String> media, Instant now) {
		this.externalUrl = url;
		this.externalUpdatedAt = externalUpdatedAt;
		this.checksum = checksum;
		this.media = new HashMap<>(media);
		this.lastSyncedAt = now;
	}

	/** Se ha mirado y no había cambios. */
	void seen(Instant now) {
		this.lastSyncedAt = now;
	}

	Instant getLastSyncedAt() {
		return lastSyncedAt;
	}

	UUID getIntegrationId() {
		return integrationId;
	}

	void relink(UUID itemId) {
		this.itemId = itemId;
	}

	UUID getItemId() {
		return itemId;
	}

	String getExternalId() {
		return externalId;
	}

	String getChecksum() {
		return checksum;
	}

	Map<String, String> getMedia() {
		return media;
	}

}
