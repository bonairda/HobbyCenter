package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/** Definición de los menús (los compone Navigation para cada usuario). */
@Service
@Transactional
class MenuAdminService {

	static final Set<String> SCOPES = Set.of("MAIN", "HOBBY", "USER", "ADMIN");

	static final Set<String> AUDIENCES = Set.of("ALL", "ANONYMOUS", "AUTHENTICATED");

	private final MenuItemRepository items;

	private final HobbyRepository hobbies;

	private final HobbyAdminService hobbyAdmin;

	private final ConfigCache cache;

	MenuAdminService(MenuItemRepository items, HobbyRepository hobbies, HobbyAdminService hobbyAdmin,
			ConfigCache cache) {
		this.items = items;
		this.hobbies = hobbies;
		this.hobbyAdmin = hobbyAdmin;
		this.cache = cache;
	}

	@Transactional(readOnly = true)
	List<MenuItem> list() {
		return items.findAllOrdered();
	}

	MenuItem create(MenuItem.Data data) {
		MenuItem item = new MenuItem(data.scope());
		item.update(validate(data, null));
		item = items.save(item);
		cache.evict();
		return item;
	}

	MenuItem update(UUID id, MenuItem.Data data) {
		MenuItem item = item(id);
		item.update(validate(data, id));
		cache.evict();
		return item;
	}

	void delete(UUID id) {
		MenuItem item = item(id);
		if (items.hasChildren(id)) {
			throw ApiException.unprocessable("menu-has-children", "Delete the child entries first");
		}
		items.delete(item);
		cache.evict();
	}

	/** Reordena: {id → sortOrder}. */
	void reorder(Map<UUID, Integer> order) {
		items.findAllById(order.keySet()).forEach(i -> i.reorder(order.get(i.getId())));
		cache.evict();
	}

	private MenuItem item(UUID id) {
		return items.findById(id).orElseThrow(() -> ApiException.notFound("Menu item"));
	}

	private MenuItem.Data validate(MenuItem.Data d, UUID self) {
		if (d.scope() == null || !SCOPES.contains(d.scope())) {
			throw ApiException.badRequest("validation", "scope must be one of " + SCOPES);
		}
		String audience = d.audience() == null ? "ALL" : d.audience();
		if (!AUDIENCES.contains(audience)) {
			throw ApiException.badRequest("validation", "audience must be one of " + AUDIENCES);
		}
		String route = d.route() == null ? "" : d.route().trim();
		if (!route.startsWith("/") || route.startsWith("//") || route.length() > 200) {
			throw ApiException.badRequest("validation", "route must be an internal path starting with /");
		}
		if (d.hobbyId() != null) {
			if (!"HOBBY".equals(d.scope())) {
				throw ApiException.badRequest("validation", "only HOBBY entries can be bound to a hobby");
			}
			hobbies.findLive(d.hobbyId()).orElseThrow(() -> ApiException.notFound("Hobby"));
		}
		if (d.requiredModule() != null && !d.requiredModule().isBlank()
				&& hobbyAdmin.modules().stream().noneMatch(m -> m.code().equals(d.requiredModule()))) {
			throw ApiException.badRequest("validation", "unknown module " + d.requiredModule());
		}
		if (d.parentId() != null) {
			if (d.parentId().equals(self)) {
				throw ApiException.badRequest("validation", "an entry cannot be its own parent");
			}
			MenuItem parent = item(d.parentId());
			if (!parent.getScope().equals(d.scope()) || parent.getParentId() != null) {
				throw ApiException.badRequest("validation", "parent must be a top-level entry of the same scope");
			}
		}
		return new MenuItem.Data(d.parentId(), d.scope(), audience, d.hobbyId(), I18n.validate("label", d.label(), true),
				HobbyAdminService.blankToNull(d.icon()), route, HobbyAdminService.blankToNull(d.requiredModule()),
				HobbyAdminService.blankToNull(d.requiredPermission()),
				HobbyAdminService.blankToNull(d.requiredFeature()), d.sortOrder(), d.visible());
	}

}
