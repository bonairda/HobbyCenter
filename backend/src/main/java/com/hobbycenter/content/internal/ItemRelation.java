package com.hobbycenter.content.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Relación dirigida entre dos items: {@code source} TYPE {@code target}. */
@Entity
@Table(name = "item_relations")
class ItemRelation {

	/** Se lee como «source es PART_OF target», «source es EXPANSION_OF target»… */
	enum Type {

		PART_OF, EXPANSION_OF, SEQUEL_OF, VARIANT_OF, CONTAINS, ADAPTATION_OF, SIDE_STORY_OF

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID sourceItemId;

	private UUID targetItemId;

	@Enumerated(EnumType.STRING)
	@Column(name = "relation_type")
	private Type type;

	private int sortOrder;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> metadata = new HashMap<>();

	private Instant createdAt;

	protected ItemRelation() {
	}

	ItemRelation(UUID sourceItemId, UUID targetItemId, Type type, int sortOrder, Instant now) {
		this.sourceItemId = sourceItemId;
		this.targetItemId = targetItemId;
		this.type = type;
		this.sortOrder = sortOrder;
		this.createdAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getSourceItemId() {
		return sourceItemId;
	}

	UUID getTargetItemId() {
		return targetItemId;
	}

	Type getType() {
		return type;
	}

	int getSortOrder() {
		return sortOrder;
	}

}
