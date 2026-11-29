package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

@Entity
@Table(name = "user_settings")
@EntityListeners(AuditingEntityListener.class)
public class UserSettings implements Persistable<UUID> {

	/** Qué partes del perfil se muestran a terceros (se usa desde la Fase 5). */
	/**
	 * @param messages quién puede empezar una conversación con la persona (ADR-094):
	 * {@code EVERYONE}, {@code FOLLOWING} (a quien sigue), {@code FRIENDS} o {@code NOBODY}
	 */
	public record Privacy(boolean showCollection, boolean showWishlist, boolean showLists, boolean showActivity,
			String messages) {

		public static final java.util.Set<String> MESSAGE_POLICIES = java.util.Set.of("EVERYONE", "FOLLOWING",
				"FRIENDS", "NOBODY");

		public Privacy {
			messages = messages == null || !MESSAGE_POLICIES.contains(messages) ? "EVERYONE" : messages;
		}

		public static Privacy defaults() {
			return new Privacy(true, true, true, true, "EVERYONE");
		}

	}

	@Id
	private UUID userId;

	private String language;

	@Enumerated(EnumType.STRING)
	private ThemeMode theme = ThemeMode.SYSTEM;

	private String timezone;

	@JdbcTypeCode(SqlTypes.JSON)
	private Privacy privacy = Privacy.defaults();

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> preferences = new HashMap<>();

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	@Transient
	private boolean isNew;

	protected UserSettings() {
	}

	public UserSettings(UUID userId, String language, String timezone) {
		this.userId = userId;
		this.language = language;
		this.timezone = timezone;
		this.isNew = true;
	}

	public void update(String language, ThemeMode theme, String timezone, Privacy privacy) {
		this.language = language;
		this.theme = theme;
		this.timezone = timezone;
		this.privacy = privacy;
	}

	@Override
	public UUID getId() {
		return userId;
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getLanguage() {
		return language;
	}

	public ThemeMode getTheme() {
		return theme;
	}

	public String getTimezone() {
		return timezone;
	}

	public Privacy getPrivacy() {
		return privacy;
	}

	public Map<String, Object> getPreferences() {
		return preferences;
	}

	/** Cambia una preferencia (apariencia, inicio…); null la quita. */
	public void setPreference(String key, Object value) {
		Map<String, Object> next = new HashMap<>(preferences == null ? Map.of() : preferences);
		if (value == null) {
			next.remove(key);
		}
		else {
			next.put(key, value);
		}
		this.preferences = next;
	}

}
