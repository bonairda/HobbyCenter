package com.hobbycenter.configuration.internal;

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

@Entity
@Table(name = "tags")
class Tag {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID hobbyId;

	private String slug;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> nameI18n = new HashMap<>();

	protected Tag() {
	}

	Tag(UUID hobbyId, String slug, Map<String, String> name) {
		this.hobbyId = hobbyId;
		this.slug = slug;
		this.nameI18n = name;
	}

	UUID getId() {
		return id;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	String getSlug() {
		return slug;
	}

	Map<String, String> getNameI18n() {
		return nameI18n;
	}

}
