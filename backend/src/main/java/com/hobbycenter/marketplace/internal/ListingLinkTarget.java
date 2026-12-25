package com.hobbycenter.marketplace.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingView;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a un anuncio: su foto, su precio y cómo está. */
@Component
class ListingLinkTarget implements LinkTarget {

	private final MarketplaceService market;

	ListingLinkTarget(MarketplaceService market) {
		this.market = market;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() != 2 || !path.get(0).equals("marketplace")
				|| path.get(1).equals("me") || path.get(1).equals("sell")) {
			return Optional.empty();
		}
		ListingView l = market.get(UUID.fromString(path.get(1)), viewer);
		return Optional.of(new LinkCard("LISTING", l.item().title(), l.item().detail(),
				l.photoUrls().isEmpty() ? l.item().coverUrl() : l.photoUrls().getFirst(), l.priceCents(), l.currency()));
	}

}
