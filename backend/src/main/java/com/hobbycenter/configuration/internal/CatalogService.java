package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.cache.annotation.Cacheable;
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

	CatalogService(HobbyRepository hobbies, ContentTypeRepository types, ContentSchemaRepository schemas,
			MenuItemRepository menu, JdbcClient jdbc) {
		this.hobbies = hobbies;
		this.types = types;
		this.schemas = schemas;
		this.menu = menu;
		this.jdbc = jdbc;
	}

	@Override
	@Cacheable(ConfigCache.ACTIVE_HOBBIES)
	public List<HobbySummary> activeHobbies() {
		Set<String> available = Set.copyOf(
				jdbc.sql("SELECT code FROM modules WHERE available").query(String.class).list());
		return hobbies.findPublished().stream().map(h -> summary(h, available)).toList();
	}

	@Override
	public Optional<HobbySummary> activeHobby(String slug) {
		return activeHobbies().stream().filter(h -> h.slug().equals(slug)).findFirst();
	}

	@Override
	public Optional<PublishedSchema> publishedSchema(UUID contentTypeId) {
		return types.findLive(contentTypeId)
			.filter(t -> t.getCurrentSchemaId() != null)
			.flatMap(t -> schemas.findById(t.getCurrentSchemaId()))
			.map(s -> new PublishedSchema(s.getId(), s.getContentTypeId(), s.getSchemaVersion(), s.toDefs()));
	}

	@Override
	@Cacheable(ConfigCache.MENU)
	public List<MenuItemDef> visibleItems() {
		return menu.findVisible().stream().map(MenuItem::toDef).toList();
	}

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
