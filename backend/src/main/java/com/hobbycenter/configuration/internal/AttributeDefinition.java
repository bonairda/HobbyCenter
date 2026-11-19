package com.hobbycenter.configuration.internal;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "attribute_definitions")
class AttributeDefinition {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "schema_id")
	private ContentSchema schema;

	@Column(name = "key")
	private String key;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> labelI18n = new HashMap<>();

	@Enumerated(EnumType.STRING)
	private AttributeType dataType;

	private boolean required;

	/**
	 * Lista JSON de opciones guardada como texto: Hibernate mapea las colecciones de
	 * records como tipos "plural" y no como JSON, así que se convierte aquí.
	 */
	@JdbcTypeCode(SqlTypes.JSON)
	private String options = "[]";

	@JdbcTypeCode(SqlTypes.JSON)
	private AttributeDef.Rules validation = AttributeDef.Rules.NONE;

	private boolean searchable;

	private boolean filterable;

	private int sortOrder;

	private String groupKey;

	protected AttributeDefinition() {
	}

	AttributeDefinition(ContentSchema schema, AttributeDef def, int sortOrder) {
		this.schema = schema;
		this.key = def.key();
		this.labelI18n = def.label();
		this.dataType = def.type();
		this.required = def.required();
		this.options = Json.write(def.options() == null ? List.of() : def.options());
		this.validation = def.rules() == null ? AttributeDef.Rules.NONE : def.rules();
		this.searchable = def.searchable();
		this.filterable = def.filterable();
		this.sortOrder = sortOrder;
		this.groupKey = def.groupKey();
	}

	AttributeDef toDef() {
		List<AttributeDef.Option> opts = options == null ? List.of()
				: Arrays.asList(Json.MAPPER.readValue(options, AttributeDef.Option[].class));
		return new AttributeDef(key, labelI18n, dataType, required, opts, validation, searchable, filterable,
				sortOrder, groupKey);
	}

	int getSortOrder() {
		return sortOrder;
	}

}
