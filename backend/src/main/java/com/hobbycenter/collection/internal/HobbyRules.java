package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;

/**
 * Reglas que dependen de la configuración del hobby: qué módulos están habilitados y
 * qué estados de seguimiento admite (ADR-036).
 */
@Component
class HobbyRules {

	static final String COLLECTION = "COLLECTION";

	static final String WISHLIST = "WISHLIST";

	static final String TRACKING = "TRACKING";

	static final String LISTS = "LISTS";

	/**
	 * Estado de seguimiento: código y etiqueta i18n (ADR-163).
	 * @param types tipos de contenido a los que vale; vacío = a todos los del hobby
	 * @param labels etiqueta propia de un tipo («Viendo» para el anime, «Leyendo» para el manga)
	 */
	record TrackingState(String code, Map<String, String> label, List<String> types,
			Map<String, Map<String, String>> labels) {

		TrackingState(String code, Map<String, String> label) {
			this(code, label, List.of(), Map.of());
		}

		/** ¿Vale para ese tipo de contenido? Sin tipo, sí. */
		boolean appliesTo(String type) {
			return type == null || types.isEmpty() || types.contains(type);
		}

		/** El nombre para ese tipo: el suyo, si lo tiene, o el del estado. */
		TrackingState forType(String type) {
			Map<String, String> own = type == null ? null : labels.get(type);
			return own == null ? this : new TrackingState(code, own, types, labels);
		}

	}

	/** Estados por defecto si el hobby no configura los suyos en el módulo TRACKING. */
	static final List<TrackingState> DEFAULT_STATES = List.of(
			new TrackingState("BACKLOG", Map.of("es", "Pendiente", "en", "Backlog")),
			new TrackingState("IN_PROGRESS", Map.of("es", "En curso", "en", "In progress")),
			new TrackingState("ON_HOLD", Map.of("es", "En pausa", "en", "On hold")),
			new TrackingState("COMPLETED", Map.of("es", "Terminado", "en", "Completed")),
			new TrackingState("DROPPED", Map.of("es", "Abandonado", "en", "Dropped")));

	private final HobbyCatalog catalog;

	HobbyRules(HobbyCatalog catalog) {
		this.catalog = catalog;
	}

	List<HobbySummary> activeHobbies() {
		return catalog.activeHobbies();
	}

	Optional<HobbySummary> activeHobby(UUID hobbyId) {
		return catalog.activeHobbies().stream().filter(h -> h.id().equals(hobbyId)).findFirst();
	}

	Optional<HobbySummary> activeHobby(String slug) {
		return catalog.activeHobby(slug);
	}

	/** Códigos de los tipos de contenido de un hobby que se siguen. */
	List<String> trackableTypes(UUID hobbyId) {
		return catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobbyId) && t.trackable())
			.map(ContentTypeSummary::code)
			.toList();
	}

	/** El tipo de contenido del hobby que son cartas (con sets, ADR-116), si tiene. */
	Optional<ContentTypeSummary> cardType(UUID hobbyId) {
		return catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobbyId) && t.setGrouping() != null)
			.findFirst();
	}

	Optional<ContentTypeSummary> contentType(UUID id) {
		return catalog.contentType(id);
	}

	/**
	 * Lo que se ve de cada fila según los módulos de su hobby: con un módulo apagado, su parte (colección, deseos
	 * o seguimiento) no aparece en listados ni cifras. Los datos se conservan y vuelven al encenderlo.
	 */
	Visibility visibility() {
		Map<UUID, HobbySummary> byId = catalog.activeHobbies()
			.stream()
			.collect(java.util.stream.Collectors.toMap(HobbySummary::id, h -> h));
		return new Visibility(byId);
	}

	record Visibility(Map<UUID, HobbySummary> hobbies) {

		private boolean on(UserItem u, String module) {
			HobbySummary h = hobbies.get(u.getHobbyId());
			return h != null && h.moduleEnabled(module);
		}

		boolean inCollection(UserItem u) {
			return u.isInCollection() && on(u, COLLECTION);
		}

		boolean inWishlist(UserItem u) {
			return u.isInWishlist() && on(u, WISHLIST);
		}

		String trackingStatus(UserItem u) {
			return u.getTrackingStatus() != null && on(u, TRACKING) ? u.getTrackingStatus() : null;
		}

	}

	boolean moduleEnabled(UUID hobbyId, String module) {
		return activeHobby(hobbyId).map(h -> h.moduleEnabled(module)).orElse(false);
	}

	/**
	 * Estados del módulo TRACKING del hobby: {@code config.states = [{code, label}]};
	 * si no hay, los de {@link #DEFAULT_STATES}.
	 */
	/** Los estados que admite un tipo de contenido del hobby, con su nombre para ese tipo (ADR-163). */
	List<TrackingState> trackingStates(HobbySummary hobby, String type) {
		return trackingStates(hobby).stream().filter(s -> s.appliesTo(type)).map(s -> s.forType(type)).toList();
	}

	List<TrackingState> trackingStates(HobbySummary hobby) {
		return hobby.modules()
			.stream()
			.filter(m -> m.code().equals(TRACKING))
			.findFirst()
			.map(m -> parse(m.config().get("states")))
			.filter(states -> !states.isEmpty())
			.orElse(DEFAULT_STATES);
	}

	@SuppressWarnings("unchecked")
	private static List<TrackingState> parse(Object raw) {
		List<TrackingState> states = new ArrayList<>();
		if (raw instanceof List<?> list) {
			for (Object entry : list) {
				if (entry instanceof Map<?, ?> map && map.get("code") instanceof String code && !code.isBlank()) {
					Object label = map.get("label");
					List<String> types = new ArrayList<>();
					if (map.get("types") instanceof List<?> t) {
						t.stream().filter(String.class::isInstance).map(String.class::cast).forEach(types::add);
					}
					Map<String, Map<String, String>> labels = new java.util.HashMap<>();
					if (map.get("labels") instanceof Map<?, ?> byType) {
						byType.forEach((k, v) -> {
							if (k instanceof String typeCode && v instanceof Map<?, ?> l) {
								labels.put(typeCode, (Map<String, String>) l);
							}
						});
					}
					states.add(new TrackingState(code,
							label instanceof Map<?, ?> l ? (Map<String, String>) l : Map.of("es", code), List.copyOf(types),
							Map.copyOf(labels)));
				}
			}
		}
		return states;
	}

}
