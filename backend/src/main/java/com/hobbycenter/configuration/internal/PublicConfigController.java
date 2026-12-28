package com.hobbycenter.configuration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Lectura pública de la configuración que la app necesita para pintarse. Los textos
 * se devuelven ya resueltos al idioma de {@code Accept-Language}.
 */
@RestController
@RequestMapping("/api/v1")
class PublicConfigController {

	private final HobbyCatalog catalog;

	private final ContentTypeRepository types;

	private final ContentSchemaRepository schemas;

	private final CategoryRepository categories;

	private final TagRepository tags;

	private final SystemSettings settings;

	private final ConfigCache cache;

	private final String webUrl;

	PublicConfigController(HobbyCatalog catalog, ContentTypeRepository types, ContentSchemaRepository schemas,
			CategoryRepository categories, TagRepository tags, SystemSettings settings,
			ConfigCache cache, @org.springframework.beans.factory.annotation.Value("${hobbycenter.identity.frontend-url}") String webUrl) {
		this.catalog = catalog;
		this.types = types;
		this.schemas = schemas;
		this.categories = categories;
		this.tags = tags;
		this.settings = settings;
		this.cache = cache;
		this.webUrl = webUrl;
	}

	record HobbyView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String description, String icon, String color, @Schema(requiredMode = REQUIRED) List<String> modules,
			@Schema(requiredMode = REQUIRED, description = "No se ofrece en menús ni Explorar (ADR-237)") boolean hidden) {

		static HobbyView of(HobbySummary h, java.util.Set<UUID> hidden) {
			return new HobbyView(h.slug(), I18n.resolve(h.name()), I18n.resolve(h.description()), h.icon(), h.color(),
					h.modules().stream().map(HobbyCatalog.EnabledModule::code).toList(), hidden.contains(h.id()));
		}

	}

	record ContentTypeView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String icon, @Schema(requiredMode = REQUIRED) boolean collectible,
			@Schema(requiredMode = REQUIRED) boolean trackable, @Schema(requiredMode = REQUIRED) int attributeCount,
			@Schema(requiredMode = REQUIRED, description = "Se puede anunciar en el mercado") boolean sellable) {
	}

	record HobbyDetailView(@Schema(requiredMode = REQUIRED) HobbyView hobby,
			@Schema(requiredMode = REQUIRED) List<ContentTypeView> contentTypes) {
	}

	record OptionView(@Schema(requiredMode = REQUIRED) String value, @Schema(requiredMode = REQUIRED) String label) {
	}

	record AttributeView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String label,
			@Schema(requiredMode = REQUIRED) AttributeType type, @Schema(requiredMode = REQUIRED) boolean required,
			@Schema(requiredMode = REQUIRED) List<OptionView> options, @Schema(requiredMode = REQUIRED) AttributeDef.Rules rules,
			@Schema(requiredMode = REQUIRED) boolean searchable, @Schema(requiredMode = REQUIRED) boolean filterable,
			String groupKey) {

		static AttributeView of(AttributeDef d) {
			return new AttributeView(d.key(), I18n.resolve(d.label()), d.type(), d.required(),
					d.options().stream().map(o -> new OptionView(o.value(), I18n.resolve(o.label()))).toList(),
					d.rules(), d.searchable(), d.filterable(), d.groupKey());
		}

	}

	record PublicSchemaView(@Schema(requiredMode = REQUIRED) String contentType,
			@Schema(requiredMode = REQUIRED) int version, @Schema(requiredMode = REQUIRED) List<AttributeView> attributes) {
	}

	record CategoryView(@Schema(requiredMode = REQUIRED) UUID id, UUID parentId,
			@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name) {
	}

	record TagView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name) {
	}

	/** Los anuncios de la cabecera van en /announcements/active (ADR-091). */
	/** @param contactEmail correo de contacto (null = no hay); {@code contactText} en el idioma de quien mira */
	record PublicSettingsView(@Schema(requiredMode = REQUIRED) boolean registrationOpen, String contactEmail,
			String contactText,
			@Schema(requiredMode = REQUIRED, description = "Dirección de la web desde otro dispositivo") String webUrl) {
	}

	/** Lo que se enseña de un tipo, en todos los idiomas: se pide en cada pantalla del hobby (ADR-310). */
	private record TypeFacts(UUID id, String code, java.util.Map<String, String> name, String icon, boolean collectible,
			boolean trackable, boolean sellable, boolean published) {
	}

	private List<TypeFacts> typesOf(UUID hobbyId) {
		return cache.get(ConfigCache.CONTENT_TYPES, "facts:" + hobbyId, () -> types.findByHobby(hobbyId)
			.stream()
			.map(t -> new TypeFacts(t.getId(), t.getCode(), t.getNameI18n(), t.getIcon(), t.isCollectible(),
					t.isTrackable(), t.isSellable(), t.getCurrentSchemaId() != null))
			.toList());
	}

	@GetMapping("/hobbies")
	List<HobbyView> listActiveHobbies() {
		java.util.Set<UUID> hidden = catalog.hiddenHobbies();
		return catalog.activeHobbies().stream().map(h -> HobbyView.of(h, hidden)).toList();
	}

	@GetMapping("/hobbies/{slug}")
	HobbyDetailView getActiveHobby(@PathVariable String slug) {
		HobbySummary hobby = activeHobby(slug);
		List<ContentTypeView> contentTypes = typesOf(hobby.id())
			.stream()
			.filter(TypeFacts::published)
			.map(t -> new ContentTypeView(t.code(), I18n.resolve(t.name()), t.icon(), t.collectible(), t.trackable(),
					catalog.publishedSchema(t.id()).map(s -> s.attributes().size()).orElse(0), t.sellable()))
			.toList();
		return new HobbyDetailView(HobbyView.of(hobby, catalog.hiddenHobbies()), contentTypes);
	}

	@GetMapping("/hobbies/{slug}/content-types/{code}/schema")
	PublicSchemaView getPublishedSchema(@PathVariable String slug, @PathVariable String code) {
		HobbySummary hobby = activeHobby(slug);
		TypeFacts type = typesOf(hobby.id())
			.stream()
			.filter(t -> t.code().equals(code))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Content type"));
		HobbyCatalog.PublishedSchema schema = catalog.publishedSchema(type.id())
			.orElseThrow(() -> ApiException.notFound("Schema"));
		return new PublicSchemaView(type.code(), schema.version(),
				schema.attributes().stream().map(AttributeView::of).toList());
	}

	@GetMapping("/hobbies/{slug}/categories")
	List<CategoryView> listHobbyCategories(@PathVariable String slug) {
		HobbySummary hobby = activeHobby(slug);
		return categories.findByHobby(hobby.id())
			.stream()
			.map(c -> new CategoryView(c.getId(), c.getParentId(), c.getSlug(), I18n.resolve(c.getNameI18n())))
			.toList();
	}

	@GetMapping("/hobbies/{slug}/tags")
	List<TagView> listHobbyTags(@PathVariable String slug, @RequestParam(required = false) String q) {
		HobbySummary hobby = activeHobby(slug);
		String query = q == null ? "" : q.trim().toLowerCase(java.util.Locale.ROOT);
		return tags.findByHobby(hobby.id())
			.stream()
			.map(t -> new TagView(t.getSlug(), I18n.resolve(t.getNameI18n())))
			.filter(t -> query.isEmpty() || t.slug().contains(query)
					|| (t.name() != null && t.name().toLowerCase(java.util.Locale.ROOT).contains(query)))
			.limit(50)
			.toList();
	}

	@GetMapping("/system/settings")
	PublicSettingsView getPublicSettings() {
		// Los avisos de la cabecera van ahora en /announcements/active (ADR-091)
		String email = settings.get(SystemSettings.CONTACT_EMAIL).map(Object::toString).filter(e -> !e.isBlank()).orElse(null);
		java.util.Map<String, String> text = new java.util.HashMap<>();
		if (settings.get(SystemSettings.CONTACT_TEXT).orElse(null) instanceof java.util.Map<?, ?> m) {
			m.forEach((lang, value) -> text.put(String.valueOf(lang), String.valueOf(value)));
		}
		return new PublicSettingsView(settings.getBoolean(SystemSettings.REGISTRATION_OPEN, true), email,
				I18n.resolve(text), webUrl);
	}

	private HobbySummary activeHobby(String slug) {
		return catalog.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

}
