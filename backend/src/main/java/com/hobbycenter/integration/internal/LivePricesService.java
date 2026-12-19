package com.hobbycenter.integration.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.hobbycenter.integration.LivePrices;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;

/** {@link LivePrices} con las fuentes activas que traen precios ({@code CatalogConnector.livePrices()}). */
@Service
class LivePricesService implements LivePrices {

	private static final Logger log = LoggerFactory.getLogger(LivePricesService.class);

	/** Como en las importaciones: lo que se guarda antes de seguir. */
	private static final int BATCH = 50;

	/** Items por consulta a la base de datos. */
	private static final int CHUNK = 1000;

	private final IntegrationRepository integrations;

	private final ExternalReferenceRepository refs;

	private final IntegrationService service;

	private final ImportEngine engine;

	private final Clock clock;

	LivePricesService(IntegrationRepository integrations, ExternalReferenceRepository refs, IntegrationService service,
			ImportEngine engine, Clock clock) {
		this.integrations = integrations;
		this.refs = refs;
		this.service = service;
		this.engine = engine;
		this.clock = clock;
	}

	@Override
	public int refresh(Collection<UUID> itemIds, Instant before) {
		List<UUID> items = itemIds.stream().distinct().toList();
		int updated = 0;
		for (Integration integration : integrations.findAll()) {
			// Una importación en marcha ya gasta el límite de la fuente: se deja para la siguiente vez
			if (!service.usable(integration) || !service.connector(integration).livePrices()
					|| service.importing(integration)) {
				continue;
			}
			updated += refresh(integration, items, before);
		}
		return updated;
	}

	private int refresh(Integration integration, List<UUID> items, Instant before) {
		List<String> ids = new ArrayList<>();
		for (int i = 0; i < items.size(); i += CHUNK) {
			ids.addAll(refs.notSeenSince(integration.getId(), items.subList(i, Math.min(items.size(), i + CHUNK)), before));
		}
		if (ids.isEmpty()) {
			return 0;
		}
		ImportEngine.Stats stats = new ImportEngine.Stats();
		try {
			ConnectorHttp.patiently(until -> {
			}, () -> {
				for (int i = 0; i < ids.size(); i += BATCH) {
					refresh(integration, ids.subList(i, Math.min(ids.size(), i + BATCH)), stats);
				}
			});
		}
		catch (RuntimeException ex) {
			log.info("Prices of {} stopped halfway: {}", integration.getCode(), ex.getMessage());
		}
		log.info("Prices of {}: {} cards requested, {} changed", integration.getCode(), ids.size(), stats.updated);
		return stats.updated;
	}

	private void refresh(Integration integration, List<String> batch, ImportEngine.Stats stats) {
		CatalogConnector connector = service.connector(integration);
		List<ExternalRecord> records = connector.fetch(service.credentials(integration), integration.getMapping(), batch);
		engine.importRecords(integration, connector, records, false, false, null, stats);
		// También las que no han cambiado o ya no existen en la fuente: hasta mañana no se vuelven a pedir
		refs.seen(integration.getId(), batch, clock.instant());
	}

}
