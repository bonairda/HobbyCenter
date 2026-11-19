package com.hobbycenter.configuration.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import com.hobbycenter.configuration.AttributeDef;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Versión del schema de un tipo de contenido. Un schema publicado es inmutable:
 * cambiarlo requiere un borrador nuevo (versión + 1).
 */
@Entity
@Table(name = "content_schemas")
@EntityListeners(AuditingEntityListener.class)
class ContentSchema {

	enum Status {

		DRAFT, PUBLISHED, DEPRECATED

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID contentTypeId;

	@Column(name = "version")
	private int schemaVersion;

	@Enumerated(EnumType.STRING)
	private Status status = Status.DRAFT;

	private Instant publishedAt;

	@OneToMany(mappedBy = "schema", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
	@OrderBy("sortOrder ASC")
	private List<AttributeDefinition> attributes = new ArrayList<>();

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	@Version
	private int lockVersion;

	protected ContentSchema() {
	}

	ContentSchema(UUID contentTypeId, int schemaVersion) {
		this.contentTypeId = contentTypeId;
		this.schemaVersion = schemaVersion;
	}

	boolean isDraft() {
		return status == Status.DRAFT;
	}

	/** Sustituye todos los atributos (solo en borrador). */
	void replaceAttributes(List<AttributeDef> defs) {
		attributes.clear();
		int order = 0;
		for (AttributeDef def : defs) {
			attributes.add(new AttributeDefinition(this, def, order++));
		}
	}

	void publish(Instant now) {
		this.status = Status.PUBLISHED;
		this.publishedAt = now;
	}

	void deprecate() {
		this.status = Status.DEPRECATED;
	}

	List<AttributeDef> toDefs() {
		return attributes.stream()
			.sorted(Comparator.comparingInt(AttributeDefinition::getSortOrder))
			.map(AttributeDefinition::toDef)
			.toList();
	}

	UUID getId() {
		return id;
	}

	UUID getContentTypeId() {
		return contentTypeId;
	}

	int getSchemaVersion() {
		return schemaVersion;
	}

	Status getStatus() {
		return status;
	}

	Instant getPublishedAt() {
		return publishedAt;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

	int getLockVersion() {
		return lockVersion;
	}

}
