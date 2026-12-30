package com.hobbycenter.configuration.internal;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.AttributeValidator;
import com.hobbycenter.configuration.AttributeValidator.ValidationError;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/**
 * Administración de hobbies, módulos por hobby, tipos de contenido y schemas
 * (Documentacion/03 · Configuration). Toda escritura invalida la caché de
 * configuración.
 */
@Service
@Transactional
class HobbyAdminService {

	static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

	static final Pattern TYPE_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,49}$");

	static final Pattern ATTRIBUTE_KEY = Pattern.compile("^[a-z][a-zA-Z0-9_]{0,59}$");

	static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

	private static final Set<AttributeType> WITH_OPTIONS = Set.of(AttributeType.ENUM, AttributeType.MULTI_ENUM);

	private final HobbyRepository hobbies;

	private final ContentTypeRepository types;

	private final ContentSchemaRepository schemas;

	private final AttributeValidator validator;

	private final ConfigCache cache;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	HobbyAdminService(HobbyRepository hobbies, ContentTypeRepository types, ContentSchemaRepository schemas,
			AttributeValidator validator, ConfigCache cache, JdbcClient jdbc, Clock clock, ApplicationEventPublisher events) {
		this.events = events;
		this.hobbies = hobbies;
		this.types = types;
		this.schemas = schemas;
		this.validator = validator;
		this.cache = cache;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	// --- Hobbies ----------------------------------------------------------------

	record HobbyData(Map<String, String> name, Map<String, String> description, String icon, String color,
			int sortOrder) {
	}

	@Transactional(readOnly = true)
	List<Hobby> listHobbies() {
		return hobbies.findAllLive();
	}

	@Transactional(readOnly = true)
	Hobby hobby(UUID id) {
		return hobbies.findLive(id).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	Hobby createHobby(String slug, HobbyData data) {
		if (slug == null || !SLUG.matcher(slug).matches()) {
			throw ApiException.badRequest("validation", "slug must be lowercase letters, numbers and dashes");
		}
		if (hobbies.findBySlug(slug).isPresent()) {
			throw ApiException.conflict("slug-taken", "A hobby with that slug already exists");
		}
		Hobby hobby = new Hobby(slug);
		apply(hobby, data);
		hobby = hobbies.save(hobby);
		cache.evict();
		return hobby;
	}

	Hobby updateHobby(UUID id, HobbyData data) {
		Hobby hobby = hobby(id);
		apply(hobby, data);
		cache.evict();
		return hobby;
	}

	/** Solo se activa si hay al menos un tipo de contenido con schema publicado. */
	Hobby activate(UUID id) {
		Hobby hobby = hobby(id);
		if (!types.hasPublishedType(id)) {
			throw ApiException.unprocessable("hobby-not-ready",
					"A hobby needs at least one content type with a published schema");
		}
		hobby.changeStatus(Hobby.Status.ACTIVE);
		cache.evict();
		return hobby;
	}

	Hobby archive(UUID id) {
		Hobby hobby = hobby(id);
		hobby.changeStatus(Hobby.Status.ARCHIVED);
		cache.evict();
		return hobby;
	}

	Hobby changeVisibility(UUID id, Hobby.Visibility visibility) {
		Hobby hobby = hobby(id);
		hobby.changeVisibility(visibility);
		cache.evict();
		return hobby;
	}

	/** Deja los hobbies en este orden (ADR-381). */
	List<Hobby> order(List<UUID> ids) {
		for (int i = 0; i < ids.size(); i++) {
			hobby(ids.get(i)).moveTo((i + 1) * 10);
		}
		cache.evict();
		hobbies.flush();
		return hobbies.findAllLive();
	}

	/** Borrado lógico; solo para hobbies que nunca se activaron (en Fase 4: sin items). */
	void deleteHobby(UUID id) {
		Hobby hobby = hobby(id);
		if (hobby.getStatus() == Hobby.Status.ACTIVE) {
			throw ApiException.unprocessable("hobby-active", "Archive the hobby before deleting it");
		}
		hobby.markDeleted(clock.instant());
		cache.evict();
	}

	private void apply(Hobby hobby, HobbyData data) {
		if (data.color() != null && !data.color().isBlank() && !COLOR.matcher(data.color()).matches()) {
			throw ApiException.badRequest("validation", "color must be #RRGGBB");
		}
		hobby.update(I18n.validate("name", data.name(), true), I18n.validate("description", data.description(), false),
				blankToNull(data.icon()), blankToNull(data.color()), data.sortOrder());
	}

	// --- Módulos ----------------------------------------------------------------

	record ModuleView(String code, Map<String, String> name, boolean available, String availableIn) {
	}

	@Transactional(readOnly = true)
	List<ModuleView> modules() {
		return jdbc.sql("SELECT code, name_i18n::text AS name, available, available_in FROM modules ORDER BY code")
			.query((rs, i) -> new ModuleView(rs.getString("code"), Json.toStringMap(rs.getString("name")),
					rs.getBoolean("available"), rs.getString("available_in")))
			.list();
	}

	Hobby setModule(UUID hobbyId, String code, boolean enabled, Map<String, Object> config, String requiredFeature) {
		boolean exists = modules().stream().anyMatch(m -> m.code().equals(code));
		if (!exists) {
			throw ApiException.notFound("Module " + code);
		}
		Hobby hobby = hobby(hobbyId);
		if ("TRACKING".equals(code)) {
			TrackingStatesConfig.check(config, types.findByHobby(hobbyId)
				.stream()
				.map(ContentType::getCode)
				.collect(java.util.stream.Collectors.toSet()));
		}
		hobby.setModule(code, enabled, config, blankToNull(requiredFeature));
		cache.evict();
		return hobby;
	}

	// --- Tipos de contenido -----------------------------------------------------

	record ContentTypeData(Map<String, String> name, String icon, boolean collectible, boolean trackable,
			boolean sellable, int sortOrder) {
	}

	@Transactional(readOnly = true)
	List<ContentType> contentTypes(UUID hobbyId) {
		hobby(hobbyId);
		return types.findByHobby(hobbyId);
	}

	@Transactional(readOnly = true)
	ContentType contentType(UUID id) {
		return types.findLive(id).orElseThrow(() -> ApiException.notFound("Content type"));
	}

	ContentType createContentType(UUID hobbyId, String code, ContentTypeData data) {
		hobby(hobbyId);
		if (code == null || !TYPE_CODE.matcher(code).matches()) {
			throw ApiException.badRequest("validation", "code must be UPPER_SNAKE_CASE (2-50 chars)");
		}
		if (types.codeTaken(hobbyId, code)) {
			throw ApiException.conflict("code-taken", "A content type with that code already exists in this hobby");
		}
		ContentType type = new ContentType(hobbyId, code);
		type.update(I18n.validate("name", data.name(), true), blankToNull(data.icon()), data.collectible(),
				data.trackable(), data.sellable(), data.sortOrder());
		type = types.save(type);
		cache.evict();
		return type;
	}

	ContentType updateContentType(UUID id, ContentTypeData data) {
		ContentType type = contentType(id);
		type.update(I18n.validate("name", data.name(), true), blankToNull(data.icon()), data.collectible(),
				data.trackable(), data.sellable(), data.sortOrder());
		cache.evict();
		return type;
	}

	/**
	 * Qué atributos del tipo hacen de set (ADR-116). Sin {@code key} se quitan los sets del tipo. Los
	 * atributos tienen que existir en su esquema publicado; la rareza y el grupo, ser de opciones.
	 */
	ContentType updateSetGrouping(UUID id, Map<String, String> grouping) {
		ContentType type = contentType(id);
		Map<String, String> clean = new java.util.LinkedHashMap<>();
		if (grouping != null) {
			grouping.forEach((k, v) -> {
				if (v != null && !v.isBlank()) {
					clean.put(k, v.trim());
				}
			});
		}
		if (!clean.containsKey("key")) {
			type.setSetGrouping(null);
			cache.evict();
			return type;
		}
		for (String k : clean.keySet()) {
			if (!java.util.Set.of("key", "name", "number", "rarity", "group", "cover", "coverValue", "price").contains(k)) {
				throw ApiException.badRequest("validation", k + ": unknown");
			}
		}
		Map<String, AttributeDef> defs = type.getCurrentSchemaId() == null ? Map.of()
				: schemas.findById(type.getCurrentSchemaId())
					.map(s -> s.toDefs().stream().collect(java.util.stream.Collectors.toMap(AttributeDef::key, d -> d)))
					.orElse(Map.of());
		clean.forEach((k, attr) -> {
			// Es un valor, no un atributo
			if ("coverValue".equals(k)) {
				return;
			}
			AttributeDef def = defs.get(attr);
			if (def == null) {
				throw ApiException.badRequest("validation", k + ": no attribute " + attr + " in the published schema");
			}
			if (("rarity".equals(k) || "group".equals(k)) && def.type() != AttributeType.ENUM) {
				throw ApiException.badRequest("validation", k + ": must be an options attribute");
			}
			if ("price".equals(k) && def.type() != AttributeType.MONEY) {
				throw ApiException.badRequest("validation", k + ": must be a money attribute");
			}
		});
		clean.putIfAbsent("name", clean.get("key"));
		type.setSetGrouping(clean);
		cache.evict();
		return type;
	}

	void deleteContentType(UUID id) {
		ContentType type = contentType(id);
		Hobby hobby = hobby(type.getHobbyId());
		if (hobby.getStatus() == Hobby.Status.ACTIVE && type.getCurrentSchemaId() != null
				&& types.findByHobby(hobby.getId()).stream().filter(t -> t.getCurrentSchemaId() != null).count() == 1) {
			throw ApiException.unprocessable("last-published-type",
					"An active hobby needs at least one published content type");
		}
		type.markDeleted(clock.instant());
		cache.evict();
	}

	// --- Schemas ----------------------------------------------------------------

	@Transactional(readOnly = true)
	List<ContentSchema> schemas(UUID typeId) {
		contentType(typeId);
		return schemas.findByType(typeId);
	}

	@Transactional(readOnly = true)
	ContentSchema schema(UUID id) {
		return schemas.findById(id).orElseThrow(() -> ApiException.notFound("Schema"));
	}

	/** Crea un borrador (versión siguiente) copiando los atributos de la versión publicada. */
	ContentSchema createDraft(UUID typeId) {
		contentType(typeId);
		if (schemas.findDraft(typeId).isPresent()) {
			throw ApiException.conflict("draft-exists", "This content type already has a draft schema");
		}
		ContentSchema draft = new ContentSchema(typeId, schemas.maxVersion(typeId) + 1);
		schemas.findPublished(typeId).ifPresent(published -> draft.replaceAttributes(published.toDefs()));
		return schemas.save(draft);
	}

	ContentSchema updateDraft(UUID schemaId, List<AttributeDef> attributes) {
		ContentSchema schema = schema(schemaId);
		requireDraft(schema);
		List<AttributeDef> defs = validateDefinitions(attributes);
		// Hibernate inserta antes de borrar: sin este flush, conservar una clave existente
		// viola el único (schema_id, key)
		schema.replaceAttributes(List.of());
		schemas.saveAndFlush(schema);
		schema.replaceAttributes(defs);
		return schema;
	}

	void discardDraft(UUID schemaId) {
		ContentSchema schema = schema(schemaId);
		requireDraft(schema);
		schemas.delete(schema);
	}

	/** Publica el borrador: la versión publicada anterior queda DEPRECATED. */
	ContentSchema publish(UUID schemaId) {
		ContentSchema schema = schema(schemaId);
		requireDraft(schema);
		if (schema.toDefs().isEmpty()) {
			throw ApiException.unprocessable("empty-schema", "A schema needs at least one attribute");
		}
		schemas.findPublished(schema.getContentTypeId()).ifPresent(previous -> {
			previous.deprecate();
			schemas.saveAndFlush(previous);
		});
		schema.publish(clock.instant());
		contentType(schema.getContentTypeId()).publish(schema.getId());
		cache.evict();
		events.publishEvent(new com.hobbycenter.configuration.ConfigurationEvents.SchemaPublished(
				schema.getContentTypeId(), schema.getId(), schema.getSchemaVersion()));
		return schema;
	}

	/** Valida valores de ejemplo contra un schema (vista previa del editor). */
	@Transactional(readOnly = true)
	List<ValidationError> validateValues(UUID schemaId, Map<String, Object> values) {
		return validator.validate(values, schema(schemaId).toDefs());
	}

	private static void requireDraft(ContentSchema schema) {
		if (!schema.isDraft()) {
			throw ApiException.unprocessable("schema-not-draft", "Published schemas are immutable; create a new draft");
		}
	}

	/** Reglas sobre las propias definiciones (claves únicas y válidas, opciones de ENUM…). */
	static List<AttributeDef> validateDefinitions(List<AttributeDef> defs) {
		if (defs == null) {
			throw ApiException.badRequest("validation", "attributes are required");
		}
		java.util.Set<String> keys = new java.util.HashSet<>();
		List<AttributeDef> clean = new java.util.ArrayList<>();
		for (AttributeDef def : defs) {
			if (def.key() == null || !ATTRIBUTE_KEY.matcher(def.key()).matches()) {
				throw ApiException.badRequest("validation",
						"attribute key '" + def.key() + "' must be camelCase starting with a letter");
			}
			if (!keys.add(def.key())) {
				throw ApiException.badRequest("validation", "duplicated attribute key '" + def.key() + "'");
			}
			if (def.type() == null) {
				throw ApiException.badRequest("validation", "attribute '" + def.key() + "' needs a type");
			}
			List<AttributeDef.Option> options = def.options() == null ? List.of() : def.options();
			if (WITH_OPTIONS.contains(def.type())) {
				// Sin opciones es una lista abierta: los valores salen de los items (ADR-139)
				java.util.Set<String> values = new java.util.HashSet<>();
				options = options.stream().map(o -> {
					if (o.value() == null || o.value().isBlank() || !values.add(o.value())) {
						throw ApiException.badRequest("validation",
								"attribute '" + def.key() + "' has empty or duplicated option values");
					}
					return new AttributeDef.Option(o.value().trim(),
							I18n.validate(def.key() + ".options.label", o.label(), true));
				}).toList();
			}
			else {
				options = List.of();
			}
			AttributeDef.Rules rules = def.rules() == null ? AttributeDef.Rules.NONE : def.rules();
			if (rules.pattern() != null) {
				try {
					Pattern.compile(rules.pattern());
				}
				catch (java.util.regex.PatternSyntaxException ex) {
					throw ApiException.badRequest("validation", "attribute '" + def.key() + "' has an invalid pattern");
				}
			}
			clean.add(new AttributeDef(def.key(), I18n.validate(def.key() + ".label", def.label(), true), def.type(),
					def.required(), options, rules, def.searchable(), def.filterable(), 0, blankToNull(def.groupKey())));
		}
		return clean;
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

}
