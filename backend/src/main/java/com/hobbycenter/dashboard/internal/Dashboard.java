package com.hobbycenter.dashboard.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Dashboard de un usuario: nombre, ámbito (global o un hobby), visibilidad, tema y widgets. */
@Entity
@Table(name = "dashboards")
@EntityListeners(AuditingEntityListener.class)
class Dashboard {

	enum Visibility {

		PRIVATE, PUBLIC

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID userId;

	private String name;

	private UUID hobbyId;

	/** Categoría del hobby ({@code ItemCatalog.parts}, ADR-245); null = todo el hobby. */
	private String part;

	@Column(name = "is_default")
	private boolean defaultDashboard;

	@Enumerated(EnumType.STRING)
	private Visibility visibility = Visibility.PRIVATE;

	private UUID templateId;

	/** El panel de otra persona del que es copia (ADR-263); null si no lo es. */
	private UUID copiedFrom;

	private String themeCode;

	@OneToMany(mappedBy = "dashboard", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	@org.hibernate.annotations.BatchSize(size = 50)
	private List<DashboardWidget> widgets = new ArrayList<>();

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

	protected Dashboard() {
	}

	Dashboard(UUID userId, String name, UUID hobbyId, UUID templateId) {
		this.userId = userId;
		this.name = name;
		this.hobbyId = hobbyId;
		this.templateId = templateId;
	}

	void update(String name, UUID hobbyId, String part, Visibility visibility, String themeCode) {
		this.name = name;
		this.hobbyId = hobbyId;
		this.part = part;
		this.visibility = visibility;
		this.themeCode = themeCode;
	}

	UUID getCopiedFrom() {
		return copiedFrom;
	}

	void setCopiedFrom(UUID source) {
		this.copiedFrom = source;
	}

	void setDefault(boolean value) {
		this.defaultDashboard = value;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
		this.defaultDashboard = false;
	}

	/** Fuerza el cambio de versión aunque solo cambien los widgets. */
	void touch(Instant now) {
		this.updatedAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getUserId() {
		return userId;
	}

	String getName() {
		return name;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	String getPart() {
		return part;
	}

	void setPart(String part) {
		this.part = part;
	}

	boolean isDefault() {
		return defaultDashboard;
	}

	Visibility getVisibility() {
		return visibility;
	}

	String getThemeCode() {
		return themeCode;
	}

	List<DashboardWidget> getWidgets() {
		return widgets;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

	int getVersion() {
		return version;
	}

}
