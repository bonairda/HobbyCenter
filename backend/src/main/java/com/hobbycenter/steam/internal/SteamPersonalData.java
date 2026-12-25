package com.hobbycenter.steam.internal;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionEvents.TrackingStatusChanged;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.content.ContentEvents.ItemMerged;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.steam.internal.SteamStore.Account;

/** Datos de Steam en la exportación personal y su borrado; y fichas del catálogo que se fusionan. */
@Component
class SteamPersonalData implements PersonalDataContributor {

	private final SteamStore store;

	private final CollectionTransfers collection;

	SteamPersonalData(SteamStore store, CollectionTransfers collection) {
		this.store = store;
		this.collection = collection;
	}

	@Override
	public String section() {
		return "steam";
	}

	@Override
	public Object export(UUID userId) {
		Account a = store.account(userId).orElse(null);
		if (a == null) {
			return Map.of();
		}
		List<Map<String, Object>> games = store.games(userId).stream().map(g -> {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("appId", g.appId());
			row.put("name", g.name());
			row.put("minutes", g.minutes());
			row.put("lastPlayedAt", g.lastPlayedAt());
			row.put("achievements", store.unlocked(userId, g.appId()));
			return row;
		}).toList();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("steamId", a.steamId());
		out.put("name", a.name());
		out.put("linkedAt", a.linkedAt());
		out.put("games", games);
		out.put("minutesPerDay", store.playtime(userId, LocalDate.EPOCH));
		return out;
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		store.unlink(e.userId());
	}

	/** Un juego que se empieza a seguir después de actualizar Steam ya trae sus logros (ADR-303). */
	@ApplicationModuleListener
	void on(TrackingStatusChanged e) {
		collection.achieved(e.userId(), store.achieved(e.userId(), e.itemId()));
	}

	@ApplicationModuleListener
	void on(ItemMerged e) {
		store.moveItem(e.itemId(), e.targetItemId());
	}

}
