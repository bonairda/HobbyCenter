package com.hobbycenter.configuration.internal;

import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.MenuCatalog;

/** Implementación de las APIs de lectura (cacheadas) del módulo. */
@Service
@Transactional(readOnly = true)
class CatalogService implements HobbyCatalog, MenuCatalog {

	private final HobbyRepository hobbies;

	private final ContentTypeRepository types;

	private final ContentSchemaRepository schemas;

	private final MenuItemRepository menu;

	private final JdbcClient jdbc;

	private final CategoryRepository categories;

	private final TagRepository tags;

	private final tools.jackson.databind.json.JsonMapper json;

	/**
	 * El propio servicio a través de su proxy: los métodos de búsqueda de un hobby o un tipo usan la
	 * lista en caché (llamarla directamente desde aquí se saltaría la caché).
	 */
	private final HobbyCatalog self;

	private final ConfigCache cache;

	private final org.springframework.beans.factory.ObjectProvider<com.hobbycenter.configuration.HobbyContent> content;

	CatalogService(HobbyRepository hobbies, ContentTypeRepository types, ContentSchemaRepository schemas,
			MenuItemRepository menu, JdbcClient jdbc, CategoryRepository categories, TagRepository tags,
			tools.jackson.databind.json.JsonMapper json,
			@org.springframework.context.annotation.Lazy HobbyCatalog self, ConfigCache cache,
			org.springframework.beans.factory.ObjectProvider<com.hobbycenter.configuration.HobbyContent> content) {
		this.content = content;
		this.self = self;
		this.cache = cache;
		this.json = json;
		this.categories = categories;
		this.tags = tags;
		this.hobbies = hobbies;
		this.types = types;
		this.schemas = schemas;
		this.menu = menu;
		this.jdbc = jdbc;
	}

	@Override
	public List<HobbySummary> activeHobbies() {
		return cache.get(ConfigCache.ACTIVE_HOBBIES, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			Set<String> available = Set.copyOf(
					jdbc.sql("SELECT code FROM modules WHERE available").query(String.class).list());
			return hobbies.findPublished().stream().map(h -> summary(h, available)).toList();
		});
	}

	@Override
	public Set<UUID> hiddenHobbies() {
		Set<UUID> withItems = content.stream()
			.flatMap(c -> c.hobbiesWithItems().stream())
			.collect(Collectors.toSet());
		// De cada hobby que no se enseña siempre, si está oculto del todo (true) o solo mientras esté vacío
		Map<UUID, Boolean> notAlways = cache.get(ConfigCache.ACTIVE_HOBBIES, "not-always-visible",
				() -> jdbc.sql("SELECT id, visibility FROM hobbies WHERE status = 'ACTIVE' AND deleted_at IS NULL AND visibility <> 'VISIBLE'")
					.query((rs, n) -> Map.entry(rs.getObject("id", UUID.class), "HIDDEN".equals(rs.getString("visibility"))))
					.list()
					.stream()
					.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
		return notAlways.entrySet()
			.stream()
			.filter(h -> h.getValue() || !withItems.contains(h.getKey()))
			.map(Map.Entry::getKey)
			.collect(Collectors.toSet());
	}

	@Override
	public Optional<HobbySummary> activeHobby(String slug) {
		return self.activeHobbies().stream().filter(h -> h.slug().equals(slug)).findFirst();
	}

	@Override
	public Optional<PublishedSchema> publishedSchema(UUID contentTypeId) {
		// Se pide en casi todas las pantallas y solo cambia al publicar otro desde la administración
		return cache.get(ConfigCache.CONTENT_TYPES, "schema:" + contentTypeId,
				() -> types.findLive(contentTypeId)
					.filter(t -> t.getCurrentSchemaId() != null)
					.flatMap(t -> schemas.findById(t.getCurrentSchemaId()))
					.map(s -> new PublishedSchema(s.getId(), s.getContentTypeId(), s.getSchemaVersion(), s.toDefs())));
	}

	@Override
	public List<ContentTypeSummary> contentTypes() {
		return cache.get(ConfigCache.CONTENT_TYPES, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			return jdbc.sql("""
					SELECT ct.id, ct.hobby_id, h.slug, h.status, ct.code, ct.name_i18n::text AS name, ct.icon,
					       ct.is_collectible, ct.is_trackable, ct.is_sellable, cs.version AS schema_version,
					       ct.set_grouping::text AS set_grouping, ct.section_attribute, ct.price_attribute
					FROM content_types ct
					JOIN hobbies h ON h.id = ct.hobby_id AND h.deleted_at IS NULL
					LEFT JOIN content_schemas cs ON cs.id = ct.current_schema_id
					WHERE ct.deleted_at IS NULL
					ORDER BY h.sort_order, h.slug, ct.sort_order, ct.code
					""")
				.query((rs, n) -> new ContentTypeSummary(rs.getObject("id", UUID.class),
						rs.getObject("hobby_id", UUID.class), rs.getString("slug"), "ACTIVE".equals(rs.getString("status")),
						rs.getString("code"), Json.toStringMap(rs.getString("name")), rs.getString("icon"),
						rs.getBoolean("is_collectible"), rs.getBoolean("is_trackable"),
						rs.getObject("schema_version", Integer.class), rs.getBoolean("is_sellable"),
						setGrouping(rs.getString("set_grouping")), rs.getString("section_attribute"),
						rs.getString("price_attribute")))
				.list();
		});
	}

	/** El JSON de {@code set_grouping}; sin clave (o sin nombre) no hay sets. */
	static HobbyCatalog.SetGrouping setGrouping(String json) {
		if (json == null) {
			return null;
		}
		Map<String, String> m = Json.toStringMap(json);
		String key = blankToNull(m.get("key"));
		String name = blankToNull(m.get("name"));
		if (key == null && name == null) {
			return null;
		}
		return new HobbyCatalog.SetGrouping(key == null ? name : key, name == null ? key : name,
				blankToNull(m.get("number")), blankToNull(m.get("rarity")), blankToNull(m.get("group")),
				blankToNull(m.get("cover")), blankToNull(m.get("coverValue")), blankToNull(m.get("price")));
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

	@Override
	public List<ContentTypeSummary> publicContentTypes() {
		return self.contentTypes().stream().filter(ContentTypeSummary::isPublic).toList();
	}

	@Override
	public Optional<ContentTypeSummary> contentType(UUID id) {
		return self.contentTypes().stream().filter(t -> t.id().equals(id)).findFirst();
	}

	@Override
	public Optional<ContentTypeSummary> contentType(String hobbySlug, String code) {
		return self.contentTypes()
			.stream()
			.filter(t -> t.hobbySlug().equals(hobbySlug) && t.code().equals(code))
			.findFirst();
	}

	@Override
	public List<CategorySummary> categories(UUID hobbyId) {
		return categories.findByHobby(hobbyId)
			.stream()
			.map(c -> new CategorySummary(c.getId(), c.getParentId(), c.getSlug(), c.getNameI18n()))
			.toList();
	}

	@Override
	public List<TagSummary> tags(UUID hobbyId) {
		return tags.findByHobbyOrGlobal(hobbyId)
			.stream()
			.map(t -> new TagSummary(t.getId(), t.getHobbyId(), t.getSlug(), t.getNameI18n()))
			.toList();
	}

	@Override
	public List<MenuItemDef> visibleItems() {
		return cache.get(ConfigCache.MENU, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			return menu.findVisible().stream().map(MenuItem::toDef).toList();
		});
	}

	@Override
	public List<com.hobbycenter.configuration.MenuCatalog.MenuOverride> hobbyOverrides() {
		return cache.get(ConfigCache.MENU_OVERRIDES, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			return jdbc.sql("SELECT hobby_id, menu_item_id, visible, label_i18n::text, sort_order, is_primary FROM hobby_menu_overrides")
				.query((rs, n) -> new com.hobbycenter.configuration.MenuCatalog.MenuOverride(rs.getObject(1, UUID.class),
						rs.getObject(2, UUID.class), rs.getBoolean(3),
						rs.getString(4) == null ? null : json.readValue(rs.getString(4), LABEL), (Integer) rs.getObject(5),
						(Boolean) rs.getObject(6)))
				.list();
		});
	}

	private static final tools.jackson.core.type.TypeReference<java.util.Map<String, String>> LABEL = new tools.jackson.core.type.TypeReference<>() {
	};

	/** Solo cuentan los módulos habilitados en el hobby y disponibles en código. */
	static HobbySummary summary(Hobby h, Set<String> availableModules) {
		List<EnabledModule> modules = h.getModules()
			.stream()
			.filter(Hobby.ModuleSetting::enabled)
			.filter(m -> availableModules.contains(m.moduleCode()))
			.map(m -> new EnabledModule(m.moduleCode(), m.config(), m.requiredFeature()))
			.sorted(java.util.Comparator.comparing(EnabledModule::code))
			.collect(Collectors.toList());
		return new HobbySummary(h.getId(), h.getSlug(), h.getNameI18n(), h.getDescriptionI18n(), h.getIcon(),
				h.getColor(), modules);
	}

}
