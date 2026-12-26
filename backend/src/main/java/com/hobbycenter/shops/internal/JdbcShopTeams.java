package com.hobbycenter.shops.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shops.ShopTeams;
import com.hobbycenter.shops.internal.ShopService.Shop;

@Component
class JdbcShopTeams implements ShopTeams {

	private final ShopService shops;

	private final JdbcClient jdbc;

	JdbcShopTeams(ShopService shops, JdbcClient jdbc) {
		this.shops = shops;
		this.jdbc = jdbc;
	}

	@Override
	public TeamShop require(UUID userId, String slug) {
		return team(userId, shops.bySlug(slug).orElseThrow(() -> ApiException.notFound("Shop")));
	}

	@Override
	public TeamShop require(UUID userId, UUID shopId) {
		return team(userId, shops.find(shopId).orElseThrow(() -> ApiException.notFound("Shop")));
	}

	private TeamShop team(UUID userId, Shop s) {
		ShopRole role = shops.requireRole(s.id(), userId, false);
		return new TeamShop(s.id(), s.slug(), s.name(), s.verified() && "ACTIVE".equals(s.status()), role.canEdit());
	}

	@Override
	public boolean has(UUID shopId, String featureKey) {
		return shops.shopHas(shopId, featureKey);
	}

	@Override
	public Map<UUID, ShopName> active(Collection<UUID> shopIds) {
		Map<UUID, ShopName> out = new HashMap<>();
		if (!shopIds.isEmpty()) {
			jdbc.sql("SELECT id, slug, name FROM shops WHERE status = 'ACTIVE' AND id IN (:ids)")
				.param("ids", shopIds)
				.query(rs -> {
					out.put(rs.getObject(1, UUID.class), new ShopName(rs.getString(2), rs.getString(3)));
				});
		}
		return out;
	}

	@Override
	public Set<UUID> members(UUID shopId) {
		return new HashSet<>(jdbc.sql("SELECT user_id FROM shop_members WHERE shop_id = :s")
			.param("s", shopId)
			.query(UUID.class)
			.list());
	}

}
