package com.hobbycenter.content;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que el equipo cambia a mano en las listas del catálogo (ADR-379): items que se añaden a una
 * expansión o a una serie, o que se quitan de ella. Volver a importar la fuente no lo deshace.
 */
public interface SetEdits {

	/** @param scopeId en una expansión, su tipo de contenido; en una serie, la serie. @param value clave de la expansión, o vacío */
	record SetScope(UUID scopeId, String value) {

		public static SetScope card(UUID contentTypeId, String value) {
			return new SetScope(contentTypeId, value);
		}

		public static SetScope series(UUID seriesId) {
			return new SetScope(seriesId, "");
		}

		public boolean isSeries() {
			return value.isEmpty();
		}

	}

	/**
	 * Pone ({@code included}) o quita esos items; los que ya estaban así se quedan igual.
	 * @return cuántos han cambiado
	 */
	int edit(SetScope set, Collection<UUID> itemIds, boolean included, UUID by);

	/** Los que se han añadido a mano. */
	Set<UUID> added(SetScope set);

	/** Los que se han quitado y siguen publicados. */
	List<UUID> removed(SetScope set);

}
