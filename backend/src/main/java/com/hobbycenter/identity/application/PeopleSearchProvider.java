package com.hobbycenter.identity.application;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.search.SearchProvider;

/** Personas por usuario o nombre (sin perfiles privados ni bloqueos; sin sesión, solo públicos). */
@Component
class PeopleSearchProvider implements SearchProvider {

	private final SocialService social;

	PeopleSearchProvider(SocialService social) {
		this.social = social;
	}

	@Override
	public String type() {
		return "PERSON";
	}

	@Override
	public List<SearchHit> search(String query, UUID viewer, int limit) {
		return social.searchPeople(viewer, query, limit)
			.stream()
			.map((p) -> new SearchHit(p.user().username(),
					p.user().displayName() != null ? p.user().displayName() : p.user().username(),
					"@" + p.user().username(), FileCatalog.thumbUrl(p.user().avatarFileId()), "person",
					"/u/" + p.user().username()))
			.toList();
	}

}
