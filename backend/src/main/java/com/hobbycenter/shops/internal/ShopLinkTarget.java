package com.hobbycenter.shops.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a la página de una tienda. */
@Component
class ShopLinkTarget implements LinkTarget {

	private final ShopService shops;

	ShopLinkTarget(ShopService shops) {
		this.shops = shops;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() < 2 || !path.get(0).equals("s")) {
			return Optional.empty();
		}
		return shops.bySlug(path.get(1))
			.filter(s -> "ACTIVE".equals(s.status()))
			.map(s -> new LinkCard("SHOP", s.name(), s.city(), FileCatalog.thumbUrl(s.logoFileId())));
	}

}
