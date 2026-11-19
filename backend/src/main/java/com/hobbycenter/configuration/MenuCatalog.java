package com.hobbycenter.configuration;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Definiciones de menú visibles (las compone Navigation). */
public interface MenuCatalog {

	List<MenuItemDef> visibleItems();

	/**
	 * @param scope MAIN, HOBBY, USER o ADMIN
	 * @param audience ALL, ANONYMOUS o AUTHENTICATED
	 * @param hobbyId solo HOBBY: null = se aplica a todos los hobbies
	 * @param route ':hobby' y ':username' se sustituyen al componer
	 */
	record MenuItemDef(UUID id, UUID parentId, String scope, String audience, UUID hobbyId, Map<String, String> label,
			String icon, String route, String requiredModule, String requiredPermission, String requiredFeature,
			int sortOrder) {
	}

}
