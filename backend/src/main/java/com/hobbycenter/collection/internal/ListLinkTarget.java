package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a una lista o a un set. */
@Component
class ListLinkTarget implements LinkTarget {

	private final ListService lists;

	private final SetService sets;

	ListLinkTarget(ListService lists, SetService sets) {
		this.lists = lists;
		this.sets = sets;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() == 2 && path.get(0).equals("lists")) {
			ListDetailView l = lists.detail(UUID.fromString(path.get(1)), Optional.of(viewer));
			return Optional.of(new LinkCard("LIST", l.name(), "@" + l.ownerUsername(),
					l.items().isEmpty() ? null : l.items().getFirst().item().coverUrl()));
		}
		if (path.size() == 4 && path.get(0).equals("h") && (path.get(2).equals("lists") || path.get(2).equals("sets"))) {
			SetService.Detail d = sets.detail(java.net.URLDecoder.decode(path.get(3), java.nio.charset.StandardCharsets.UTF_8),
					viewer);
			SetService.SetInfo s = d.progress().set();
			UUID cover = s.coverItemId() == null || d.items().get(s.coverItemId()) == null ? null
					: d.items().get(s.coverItemId()).coverFileId();
			return Optional.of(new LinkCard(s.ownerId() == null ? "SET" : "LIST", s.name(),
					d.progress().ownerUsername() == null ? sets.groupLabel(s) : "@" + d.progress().ownerUsername(),
					FileCatalog.thumbUrl(cover)));
		}
		return Optional.empty();
	}

}
