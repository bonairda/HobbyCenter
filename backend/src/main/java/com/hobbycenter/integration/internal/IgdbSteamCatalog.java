package com.hobbycenter.integration.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.integration.SteamCatalog;
import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;

/** Juegos de Steam a través de IGDB (ADR-133). */
@Component
class IgdbSteamCatalog implements SteamCatalog {

	private final IntegrationRepository integrations;

	private final IntegrationService service;

	private final IgdbConnector igdb;

	private final ImportEngine engine;

	IgdbSteamCatalog(IntegrationRepository integrations, IntegrationService service, IgdbConnector igdb,
			ImportEngine engine) {
		this.integrations = integrations;
		this.service = service;
		this.igdb = igdb;
		this.engine = engine;
	}

	@Override
	public boolean available() {
		return integrations.findByCode(IgdbConnector.CODE).filter(service::usable).isPresent();
	}

	@Override
	public UUID gameType() {
		return integrations.findByCode(IgdbConnector.CODE).map(Integration::getTargetContentTypeId).orElse(null);
	}

	@Override
	public Map<String, UUID> resolve(Collection<String> appIds, UUID actorId) {
		Integration integration = integrations.findByCode(IgdbConnector.CODE).filter(service::usable).orElse(null);
		if (integration == null || appIds.isEmpty()) {
			return Map.of();
		}
		try {
			Map<String, String> credentials = service.credentials(integration);
			Map<String, List<String>> games = igdb.steamGames(credentials, appIds);
			Set<String> all = new java.util.HashSet<>();
			games.values().forEach(all::addAll);
			Map<String, UUID> items = new HashMap<>(engine.importedItems(integration, all));
			// Si un número de Steam lleva a varias fichas, vale la que ya está en el catálogo
			Map<String, String> chosen = new HashMap<>();
			List<String> missing = new ArrayList<>();
			games.forEach((appId, ids) -> {
				String id = ids.stream().filter(items::containsKey).findFirst().orElse(ids.getFirst());
				chosen.put(appId, id);
				if (!items.containsKey(id)) {
					missing.add(id);
				}
			});
			if (!missing.isEmpty()) {
				List<ExternalRecord> records = igdb.fetch(credentials, integration.getMapping(), missing);
				items.putAll(engine.importRecords(integration, igdb, records, false, false, actorId, new ImportEngine.Stats()));
			}
			Map<String, UUID> out = new HashMap<>();
			chosen.forEach((appId, id) -> {
				if (items.get(id) != null) {
					out.put(appId, items.get(id));
				}
			});
			return out;
		}
		catch (ConnectorException ex) {
			throw new SteamCatalogUnavailable(ex.getMessage(), ex);
		}
	}

}
