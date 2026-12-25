package com.hobbycenter.community.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.community.internal.CommunityDtos.CommunityView;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a una comunidad, a uno de sus foros o a un tema. Verlos aquí no marca el tema como leído. */
@Component
class CommunityLinkTarget implements LinkTarget {

	private final CommunityService communities;

	private final JdbcClient jdbc;

	CommunityLinkTarget(CommunityService communities, JdbcClient jdbc) {
		this.communities = communities;
		this.jdbc = jdbc;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() < 2 || !path.get(0).equals("c")) {
			return Optional.empty();
		}
		if (path.size() == 4 && path.get(2).equals("t")) {
			return jdbc.sql("""
					SELECT t.title, c.name, c.avatar_file_id FROM topics t JOIN communities c ON c.id = t.community_id
					WHERE t.id = :id AND t.deleted_at IS NULL AND """ + " " + CommunitySearchProviders.READABLE)
				.param("id", UUID.fromString(path.get(3)))
				.param("viewer", viewer)
				.query((rs, n) -> new LinkCard("TOPIC", rs.getString("title"), rs.getString("name"),
						FileCatalog.thumbUrl(rs.getObject("avatar_file_id", UUID.class))))
				.optional();
		}
		CommunityView c = communities.view(path.get(1), viewer);
		return Optional.of(new LinkCard("COMMUNITY", c.name(), c.hobbyName(), c.avatarUrl()));
	}

}
