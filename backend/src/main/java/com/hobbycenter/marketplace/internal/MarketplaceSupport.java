package com.hobbycenter.marketplace.internal;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.marketplace.MarketplaceCatalog;

/**
 * Piezas auxiliares del mercado: API para Moderation, caducidad diaria de anuncios,
 * exportación RGPD y limpieza al anonimizar.
 */
@Component
class MarketplaceSupport implements MarketplaceCatalog, PersonalDataContributor {

	private static final Logger log = LoggerFactory.getLogger(MarketplaceSupport.class);

	private final MarketplaceService service;

	MarketplaceSupport(MarketplaceService service) {
		this.service = service;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ListingRef> listing(UUID listingId) {
		return service.listingById(listingId)
			.map(l -> new ListingRef(l.id(), l.sellerId(), service.title(l.itemId()), "/marketplace/" + l.id(),
					l.hobbyId()));
	}

	@Override
	@Transactional
	public boolean removeListing(UUID listingId) {
		return service.removeListing(listingId);
	}

	@Override
	public String section() {
		return "marketplace";
	}

	@Override
	@Transactional(readOnly = true)
	public Map<String, Object> export(UUID userId) {
		return service.export(userId);
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		service.anonymize(e.userId());
	}

	/** Caduca cada noche los anuncios activos vencidos. */
	@Scheduled(cron = "0 20 3 * * *", zone = "UTC")
	@Transactional
	public void expireListings() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("marketplace.expire", java.time.Duration.ofMinutes(10), () -> {
			int n = service.expire();
			if (n > 0) {
				log.info("{} marketplace listings expired", n);
			}
		});
	}

}
