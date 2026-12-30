package com.hobbycenter.configuration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Hobby configurable (agregado raíz) con sus módulos habilitados. */
@Entity
@Table(name = "hobbies")
@EntityListeners(AuditingEntityListener.class)
class Hobby {

	enum Status {

		DRAFT, ACTIVE, ARCHIVED

	}

	/** Si se ofrece en los menús (ADR-237): AUTO, solo cuando tiene algo publicado. */
	enum Visibility {

		AUTO, VISIBLE, HIDDEN

	}

	/** Fila de hobby_modules. */
	@Embeddable
	static class ModuleSetting {

		@Column(name = "module_code")
		private String moduleCode;

		private boolean enabled;

		@JdbcTypeCode(SqlTypes.JSON)
		private Map<String, Object> config = new HashMap<>();

		private String requiredFeature;

		protected ModuleSetting() {
		}

		ModuleSetting(String moduleCode, boolean enabled, Map<String, Object> config, String requiredFeature) {
			this.moduleCode = moduleCode;
			this.enabled = enabled;
			this.config = config == null ? new HashMap<>() : config;
			this.requiredFeature = requiredFeature;
		}

		String moduleCode() {
			return moduleCode;
		}

		boolean enabled() {
			return enabled;
		}

		Map<String, Object> config() {
			return config;
		}

		String requiredFeature() {
			return requiredFeature;
		}

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private String slug;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> nameI18n = new HashMap<>();

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> descriptionI18n = new HashMap<>();

	private String icon;

	private String color;

	@Enumerated(EnumType.STRING)
	private Status status = Status.DRAFT;

	@Enumerated(EnumType.STRING)
	private Visibility visibility = Visibility.AUTO;

	private int sortOrder;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "hobby_modules", joinColumns = @JoinColumn(name = "hobby_id"))
	private Set<ModuleSetting> modules = new HashSet<>();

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

	protected Hobby() {
	}

	Hobby(String slug) {
		this.slug = slug;
	}

	void update(Map<String, String> name, Map<String, String> description, String icon, String color,
			int sortOrder) {
		this.nameI18n = name;
		this.descriptionI18n = description;
		this.icon = icon;
		this.color = color;
		this.sortOrder = sortOrder;
	}

	Visibility getVisibility() {
		return visibility;
	}

	void changeVisibility(Visibility visibility) {
		this.visibility = visibility;
	}

	void changeStatus(Status status) {
		this.status = status;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
		this.status = Status.ARCHIVED;
	}

	void setModule(String code, boolean enabled, Map<String, Object> config, String requiredFeature) {
		modules.removeIf(m -> m.moduleCode().equals(code));
		modules.add(new ModuleSetting(code, enabled, config, requiredFeature));
	}

	Optional<ModuleSetting> module(String code) {
		return modules.stream().filter(m -> m.moduleCode().equals(code)).findFirst();
	}

	UUID getId() {
		return id;
	}

	String getSlug() {
		return slug;
	}

	Map<String, String> getNameI18n() {
		return nameI18n;
	}

	Map<String, String> getDescriptionI18n() {
		return descriptionI18n;
	}

	String getIcon() {
		return icon;
	}

	String getColor() {
		return color;
	}

	Status getStatus() {
		return status;
	}

	int getSortOrder() {
		return sortOrder;
	}

	void moveTo(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	Set<ModuleSetting> getModules() {
		return modules;
	}

	int getVersion() {
		return version;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

}
