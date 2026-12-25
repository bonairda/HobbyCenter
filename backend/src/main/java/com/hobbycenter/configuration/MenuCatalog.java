package com.hobbycenter.configuration;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Definiciones de menú visibles (las compone Navigation). */
public interface MenuCatalog {

	List<MenuItemDef> visibleItems();

	/** Ajustes del menú de cada hobby: ocultar, renombrar o reordenar una entrada solo en ese hobby. */
	List<MenuOverride> hobbyOverrides();

	/**
	 * @param label texto propio en ese hobby; null = el de la entrada
	 * @param sortOrder orden propio; null = el de la entrada
	 * @param primary sección principal de ese hobby: va en su barra y destacada en su inicio (ADR-164);
	 * null = sin decidir
	 */
	record MenuOverride(UUID hobbyId, UUID menuItemId, boolean visible, Map<String, String> label, Integer sortOrder,
			Boolean primary) {
	}

	/**
	 * @param scope MAIN, HOBBY, USER o ADMIN
	 * @param audience ALL, ANONYMOUS o AUTHENTICATED
	 * @param hobbyId solo HOBBY: null = se aplica a todos los hobbies
	 * @param route ':hobby' y ':username' se sustituyen al componer
	 * @param alternativeModule con requiredModule, vale cualquiera de los dos (ADR-312)
	 */
	record MenuItemDef(UUID id, UUID parentId, String scope, String audience, UUID hobbyId, Map<String, String> label,
			String icon, String route, String requiredModule, String alternativeModule, String requiredPermission,
			String requiredFeature, int sortOrder) {

		/** ¿Está encendido alguno de los módulos que necesita? */
		public boolean availableWith(java.util.function.Predicate<String> enabled) {
			return requiredModule == null || enabled.test(requiredModule)
					|| alternativeModule != null && enabled.test(alternativeModule);
		}

	}

}
