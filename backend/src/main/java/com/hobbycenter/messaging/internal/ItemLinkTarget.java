package com.hobbycenter.messaging.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a la ficha de un item. */
@Component
class ItemLinkTarget implements LinkTarget {

	private final MessageItems items;

	ItemLinkTarget(MessageItems items) {
		this.items = items;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() != 4 || !path.get(0).equals("h") || !path.get(2).equals("items")) {
			return Optional.empty();
		}
		UUID id = UUID.fromString(path.get(3));
		return Optional.ofNullable(items.find(List.of(id)).get(id))
			.map(i -> new LinkCard("ITEM", i.title(), i.year() == null ? null : i.year().toString(), i.coverUrl()));
	}

}
