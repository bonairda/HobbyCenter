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

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Categoría de un hobby (árbol mediante parentId). */
@Entity
@Table(name = "categories")
@EntityListeners(AuditingEntityListener.class)
class Category {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID hobbyId;

	private UUID parentId;

	private String slug;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> nameI18n = new HashMap<>();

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

	protected Category() {
	}

	Category(UUID hobbyId) {
		this.hobbyId = hobbyId;
	}

	void update(UUID parentId, String slug, Map<String, String> name, int sortOrder) {
		this.parentId = parentId;
		this.slug = slug;
		this.nameI18n = name;
		this.sortOrder = sortOrder;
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

	UUID getParentId() {
		return parentId;
	}

	String getSlug() {
		return slug;
	}

	Map<String, String> getNameI18n() {
		return nameI18n;
	}

	int getSortOrder() {
		return sortOrder;
	}

}
