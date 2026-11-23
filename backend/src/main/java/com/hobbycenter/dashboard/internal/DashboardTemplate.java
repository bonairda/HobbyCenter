package com.hobbycenter.dashboard.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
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
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plantilla de dashboard: del sistema ({@code code}, p.ej. HOME) o compartida por un
 * usuario. El layout es una lista de records, así que se guarda como texto JSON
 * (Hibernate trata las listas de records como binario).
 */
@Entity
@Table(name = "dashboard_templates")
@EntityListeners(AuditingEntityListener.class)
class DashboardTemplate {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** Un widget de la plantilla, en orden de colocación. */
	record Slot(String widget, int w, int h, Map<String, Object> config) {
	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private String code;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> nameI18n = new HashMap<>();

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> descriptionI18n = new HashMap<>();

	private UUID hobbyId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "layout")
	private String layoutJson = "[]";

	@Column(name = "is_public")
	private boolean publicTemplate = true;

	private UUID authorUserId;

	/** Revisión por administración de una plantilla compartida (null = pendiente). */
	private Instant reviewedAt;

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	protected DashboardTemplate() {
	}

	DashboardTemplate(UUID authorUserId, Map<String, String> name, Map<String, String> description, UUID hobbyId,
			List<Slot> layout) {
		this.authorUserId = authorUserId;
		this.nameI18n = new HashMap<>(name);
		this.descriptionI18n = new HashMap<>(description);
		this.hobbyId = hobbyId;
		this.layoutJson = JSON.writeValueAsString(layout);
		// Las que comparte un usuario esperan revisión antes de verse en la galería
		this.publicTemplate = false;
	}

	boolean pendingReview() {
		return reviewedAt == null;
	}

	void review(boolean approved, Instant now) {
		this.reviewedAt = now;
		this.publicTemplate = approved;
	}

	List<Slot> layout() {
		return JSON.readValue(layoutJson, new TypeReference<List<Slot>>() {
		});
	}

	void setPublic(boolean value) {
		this.publicTemplate = value;
	}

	UUID getId() {
		return id;
	}

	String getCode() {
		return code;
	}

	Map<String, String> getNameI18n() {
		return nameI18n;
	}

	Map<String, String> getDescriptionI18n() {
		return descriptionI18n;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	boolean isPublic() {
		return publicTemplate;
	}

	UUID getAuthorUserId() {
		return authorUserId;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

}
