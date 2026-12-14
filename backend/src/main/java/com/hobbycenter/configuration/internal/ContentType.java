package com.hobbycenter.configuration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Tipo de contenido de un hobby (Game, Card, Set…). */
@Entity
@Table(name = "content_types")
@EntityListeners(AuditingEntityListener.class)
class ContentType {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID hobbyId;

	private String code;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> nameI18n = new HashMap<>();

	private String icon;

	@Column(name = "is_collectible")
	private boolean collectible = true;

	/** Se puede anunciar en el mercado (p. ej. un juego sí; un anime, que solo se sigue, no). */
	@Column(name = "is_sellable")
	private boolean sellable = true;

	@Column(name = "is_trackable")
	private boolean trackable;

	private UUID currentSchemaId;

	/** Qué atributos hacen de set (ADR-116): key, name, number, rarity, group. Null: sin sets. */
	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> setGrouping;

	private int sortOrder;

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

	protected ContentType() {
	}

	ContentType(UUID hobbyId, String code) {
		this.hobbyId = hobbyId;
		this.code = code;
	}

	void update(Map<String, String> name, String icon, boolean collectible, boolean trackable, boolean sellable,
			int sortOrder) {
		this.nameI18n = name;
		this.icon = icon;
		this.collectible = collectible;
		// Solo se vende lo que se puede tener en la colección
		this.sellable = sellable && collectible;
		this.trackable = trackable;
		this.sortOrder = sortOrder;
	}

	void publish(UUID schemaId) {
		this.currentSchemaId = schemaId;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	String getCode() {
		return code;
	}

	Map<String, String> getNameI18n() {
		return nameI18n;
	}

	String getIcon() {
		return icon;
	}

	boolean isCollectible() {
		return collectible;
	}

	boolean isSellable() {
		return sellable;
	}

	boolean isTrackable() {
		return trackable;
	}

	Map<String, String> getSetGrouping() {
		return setGrouping;
	}

	void setSetGrouping(Map<String, String> setGrouping) {
		this.setGrouping = setGrouping;
	}

	UUID getCurrentSchemaId() {
		return currentSchemaId;
	}

	int getSortOrder() {
		return sortOrder;
	}

	int getVersion() {
		return version;
	}

}
