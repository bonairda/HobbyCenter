package com.hobbycenter.content.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.SetGrouping;
import com.hobbycenter.content.ItemCatalog.Wanted;

import tools.jackson.databind.json.JsonMapper;

/**
 * Cuándo dos items con un título parecido no son el mismo (ADR-148): otro año o, en las cartas, otro
 * juego, edición o número. La comparación la hace {@code hc_item_conflict} en la base de datos; aquí
 * se le dan los atributos de cada tipo ({@code set_grouping}).
 */
@Component
class ItemConflicts {

	private final HobbyCatalog catalog;

	private final JsonMapper json;

	ItemConflicts(HobbyCatalog catalog, JsonMapper json) {
		this.catalog = catalog;
		this.json = json;
	}

	SetGrouping grouping(UUID contentTypeId) {
		return catalog.contentType(contentTypeId).map(ContentTypeSummary::setGrouping).orElse(null);
	}

	/** JSON con los atributos de la edición de cada tipo: {@code {"<id del tipo>": {"key": …}}}. */
	String groupings(Collection<UUID> contentTypeIds) {
		Map<String, Map<String, String>> out = new HashMap<>();
		contentTypeIds.forEach(id -> out.put(id.toString(), keys(id)));
		return json.writeValueAsString(out);
	}

	/** Lo buscado, con la forma de los atributos de un item de ese tipo. */
	String attributes(UUID contentTypeId, Wanted w) {
		Map<String, String> out = new HashMap<>();
		if (w.year() != null) {
			out.put("year", w.year().toString());
		}
		SetGrouping g = grouping(contentTypeId);
		if (g != null) {
			// No se sabe si es el código o el nombre: vale con que coincida uno
			for (String attribute : List.of(g.key(), g.name())) {
				if (w.set() != null && !w.set().isBlank()) {
					out.put(attribute, w.set().strip());
				}
			}
			if (g.number() != null && w.number() != null && !w.number().isBlank()) {
				out.put(g.number(), w.number().strip());
			}
		}
		return json.writeValueAsString(out);
	}

	private Map<String, String> keys(UUID contentTypeId) {
		SetGrouping g = grouping(contentTypeId);
		Map<String, String> out = new HashMap<>();
		if (g != null) {
			out.put("key", g.key());
			out.put("name", g.name());
			out.put("number", g.number());
			out.put("group", g.group());
		}
		else {
			// Sin sets, al menos la sección: la caja de un juego no es la de otro (ADR-332)
			out.put("group", catalog.contentType(contentTypeId).map(ContentTypeSummary::sectionAttribute).orElse(null));
		}
		return out;
	}

}
