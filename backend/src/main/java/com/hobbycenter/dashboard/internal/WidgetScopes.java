package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.HobbyPart;
import com.hobbycenter.shared.web.ApiException;

/**
 * Qué mira cada widget (ADR-245): el ámbito del panel o el de la sección en la que está. Una sección es un
 * widget {@value #SECTION} que manda sobre los que le siguen, hasta la próxima; las de nivel 2 van dentro
 * de la de nivel 1 que tienen encima y heredan su hobby.
 */
@Component
class WidgetScopes {

	static final String SECTION = "SECTION";

	private final HobbyCatalog hobbies;

	private final ItemCatalog items;

	WidgetScopes(HobbyCatalog hobbies, ItemCatalog items) {
		this.hobbies = hobbies;
		this.items = items;
	}

	/**
	 * @param hobby null = todos
	 * @param part categoría del hobby; null = entero
	 * @param gone el hobby que se eligió ya no está activo
	 */
	record Scope(HobbySummary hobby, HobbyPart part, boolean gone) {

		static final Scope ALL = new Scope(null, null, false);

		String partCode() {
			return part == null ? null : part.code();
		}

		/** La sección (ADR-124), si la categoría lo es: noticias y comunidades se guardan por ella. */
		String section() {
			return part != null && part.section() ? part.code() : null;
		}

	}

	Scope of(Dashboard dashboard) {
		if (dashboard.getHobbyId() == null) {
			return Scope.ALL;
		}
		return hobbies.activeHobbies()
			.stream()
			.filter(h -> h.id().equals(dashboard.getHobbyId()))
			.findFirst()
			.map(h -> new Scope(h, find(h, dashboard.getPart()).orElse(null), false))
			.orElse(new Scope(null, null, true));
	}

	/** El de cada widget, en su orden; el de una sección es el que da a los suyos. */
	List<Scope> of(Dashboard dashboard, List<DashboardWidget> widgets) {
		Scope base = of(dashboard);
		Scope top = base;
		Scope current = base;
		List<Scope> out = new java.util.ArrayList<>();
		for (DashboardWidget w : widgets) {
			if (SECTION.equals(w.getWidgetCode())) {
				boolean nested = level(w.getConfig()) == 2;
				current = inside(nested ? top : base, w.getConfig());
				if (!nested) {
					top = current;
				}
			}
			out.add(current);
		}
		return out;
	}

	static int level(Map<String, Object> config) {
		return config.get("level") instanceof Number n && n.intValue() == 2 ? 2 : 1;
	}

	private Scope inside(Scope parent, Map<String, Object> config) {
		String slug = text(config, "hobby");
		String part = text(config, "part");
		if (parent.gone()) {
			return parent;
		}
		// Dentro de un hobby no se sale a otro: como mucho, a una de sus categorías
		if (parent.hobby() != null) {
			return part == null ? parent : new Scope(parent.hobby(), find(parent.hobby(), part).orElse(parent.part()), false);
		}
		if (slug == null) {
			return parent;
		}
		return hobbies.activeHobby(slug)
			.map(h -> new Scope(h, find(h, part).orElse(null), false))
			.orElse(new Scope(null, null, true));
	}

	/** Lo que llega de fuera: un hobby o una categoría que no existen son un error. */
	Scope require(String hobbySlug, String part) {
		if (hobbySlug == null || hobbySlug.isBlank()) {
			return Scope.ALL;
		}
		HobbySummary hobby = hobbies.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		if (part == null || part.isBlank()) {
			return new Scope(hobby, null, false);
		}
		return new Scope(hobby, find(hobby, part)
			.orElseThrow(() -> ApiException.badRequest("validation", "part: unknown category of the hobby")), false);
	}

	/**
	 * Un panel visto desde un hobby o un juego (ADR-256): lo que no dice de qué es se queda en él. Lo que ya
	 * es de una categoría, o de otro hobby, sigue siendo lo que dice.
	 */
	static Scope within(Scope own, Scope place) {
		if (own.gone() || place.hobby() == null || own.hobby() == null) {
			return own.gone() || place.hobby() == null ? own : place;
		}
		return own.part() == null && own.hobby().id().equals(place.hobby().id()) ? place : own;
	}

	private Optional<HobbyPart> find(HobbySummary hobby, String part) {
		return part == null || part.isBlank() ? Optional.empty()
				: items.parts(hobby.id()).stream().filter(p -> p.code().equals(part)).findFirst();
	}

	private static String text(Map<String, Object> config, String key) {
		return config.get(key) instanceof String s && !s.isBlank() ? s : null;
	}

}
