package com.hobbycenter.collection.internal;

import java.time.Instant;
import java.util.UUID;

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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Lista personalizada de items (ordenada, pública o privada). Sus items: user_list_items. */
@Entity
@Table(name = "user_lists")
@EntityListeners(AuditingEntityListener.class)
class UserList {

	enum Visibility {

		PUBLIC, PRIVATE

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID userId;

	private UUID hobbyId;

	private String name;

	private String description;

	@Enumerated(EnumType.STRING)
	private Visibility visibility = Visibility.PUBLIC;

	@Column(name = "is_ranked")
	private boolean ranked;

	/** Se sigue como un set: se marca lo que se tiene (ADR-116). Necesita hobby. */
	@Column(name = "is_set")
	private boolean set;

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	private Instant deletedAt;

	protected UserList() {
	}

	UserList(UUID userId) {
		this.userId = userId;
	}

	void update(UUID hobbyId, String name, String description, Visibility visibility, boolean ranked) {
		this.hobbyId = hobbyId;
		this.name = name;
		this.description = description;
		this.visibility = visibility;
		this.ranked = ranked;
	}

	boolean isSet() {
		return set;
	}

	void setSet(boolean set) {
		this.set = set;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getUserId() {
		return userId;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	String getName() {
		return name;
	}

	String getDescription() {
		return description;
	}

	Visibility getVisibility() {
		return visibility;
	}

	boolean isRanked() {
		return ranked;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

}
