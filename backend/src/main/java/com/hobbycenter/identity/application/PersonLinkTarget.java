package com.hobbycenter.identity.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces al perfil de alguien, si quien mira puede verlo. */
@Component
class PersonLinkTarget implements LinkTarget {

	private final UserDirectory users;

	PersonLinkTarget(UserDirectory users) {
		this.users = users;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() < 2 || !path.get(0).equals("u")) {
			return Optional.empty();
		}
		return users.byUsername(path.get(1))
			.filter(u -> u.id().equals(viewer) || users.canViewProfile(u, viewer))
			.map(u -> new LinkCard("PERSON",
					u.displayName() == null || u.displayName().isBlank() ? u.username() : u.displayName(),
					"@" + u.username(), FileCatalog.thumbUrl(u.avatarFileId())));
	}

}
