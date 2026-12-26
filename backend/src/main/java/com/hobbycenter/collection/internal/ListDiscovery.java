package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.DiscoveredListPage;
import com.hobbycenter.collection.internal.CollectionDtos.DiscoveredListView;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * «De la gente» (ADR-330): las listas públicas de otras personas sobre un hobby (y su sección), las más
 * guardadas primero. Una lista no dice siempre de qué hobby es: cuenta si al menos la mitad de lo que lleva
 * es de él.
 */
@Service
@Transactional(readOnly = true)
class ListDiscovery {

	/** Listas que se miran como mucho, y cuántos items de cada una para saber de qué va. */
	private static final int CANDIDATES = 300;

	private static final int SAMPLE = 30;

	private static final int COVERS = 4;

	private final JdbcClient jdbc;

	private final HobbyRules rules;

	private final ItemRefs refs;

	private final ItemCatalog items;

	private final UserDirectory users;

	private final ListSharing sharing;

	ListDiscovery(JdbcClient jdbc, HobbyRules rules, ItemRefs refs, ItemCatalog items, UserDirectory users,
			ListSharing sharing) {
		this.jdbc = jdbc;
		this.rules = rules;
		this.refs = refs;
		this.items = items;
		this.users = users;
		this.sharing = sharing;
	}

	private record Candidate(UUID id, UUID userId, String name, String description, boolean set, long saves, int size) {
	}

	DiscoveredListPage discover(UUID viewer, String hobbySlug, String section, int page, int size) {
		var hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		List<Candidate> found = visible(viewer, candidates(viewer, hobby.id()));
		Map<UUID, List<UUID>> content = sample(found);
		Map<UUID, ItemSummary> summaries = refs
			.summaries(content.values().stream().flatMap(List::stream).distinct().toList());
		Set<UUID> here = new HashSet<>();
		summaries.forEach((id, s) -> {
			if (s.published() && s.hobbyId().equals(hobby.id())) {
				here.add(id);
			}
		});
		Set<UUID> matching = section == null || section.isBlank() ? here : items.inSection(here, section);
		List<Candidate> about = found.stream().filter(c -> {
			List<UUID> inside = content.getOrDefault(c.id(), List.of());
			return !inside.isEmpty() && inside.stream().filter(matching::contains).count() * 2 >= inside.size();
		}).toList();

		int p = Math.max(0, page);
		int s = Math.clamp(size, 1, 48);
		List<Candidate> shown = about.stream().skip((long) p * s).limit(s).toList();
		Map<UUID, PublicUser> owners = users.byIds(shown.stream().map(Candidate::userId).distinct().toList());
		Set<UUID> saved = new HashSet<>(sharing.saved(viewer));
		return new DiscoveredListPage(shown.stream().map(c -> {
			PublicUser owner = owners.get(c.userId());
			List<String> covers = content.get(c.id())
				.stream()
				.filter(matching::contains)
				.map(i -> FileCatalog.thumbUrl(summaries.get(i).coverFileId()))
				.filter(Objects::nonNull)
				.limit(COVERS)
				.toList();
			return new DiscoveredListView(c.id(), c.name(), c.description(), c.set(), owner.username(),
					owner.displayName(), c.size(), c.saves(), saved.contains(c.id()), covers);
		}).toList(), p, s, about.size());
	}

	private List<Candidate> candidates(UUID viewer, UUID hobbyId) {
		return jdbc.sql("""
				SELECT l.id, l.user_id, l.name, l.description, l.is_set AS set,
				       (SELECT count(*) FROM user_list_saves s WHERE s.list_id = l.id) AS saves,
				       (SELECT count(*) FROM user_list_items i WHERE i.list_id = l.id) AS size
				FROM user_lists l
				WHERE l.visibility = 'PUBLIC' AND l.deleted_at IS NULL AND l.user_id <> :viewer
				  AND (l.hobby_id = :hobby OR l.hobby_id IS NULL)
				  AND EXISTS (SELECT 1 FROM user_list_items i WHERE i.list_id = l.id)
				ORDER BY saves DESC, l.updated_at DESC, l.id
				LIMIT :limit
				""")
			.param("viewer", viewer)
			.param("hobby", hobbyId)
			.param("limit", CANDIDATES)
			.query(Candidate.class)
			.list();
	}

	/** Sin las de quien no enseña sus listas ni las de gente con la que hay un bloqueo. */
	private List<Candidate> visible(UUID viewer, List<Candidate> all) {
		Set<UUID> blocked = sharing.blocked(viewer);
		Map<UUID, PublicUser> owners = users.byIds(all.stream().map(Candidate::userId).distinct().toList());
		Map<UUID, Boolean> sees = new java.util.HashMap<>();
		owners.forEach((id, o) -> sees.put(id, !blocked.contains(id) && users.canSee(o, viewer, o.showLists())));
		return all.stream().filter(c -> sees.getOrDefault(c.userId(), false)).toList();
	}

	private Map<UUID, List<UUID>> sample(List<Candidate> lists) {
		Map<UUID, List<UUID>> out = new LinkedHashMap<>();
		if (!lists.isEmpty()) {
			jdbc.sql("""
					SELECT list_id, item_id FROM (
					  SELECT list_id, item_id, row_number() OVER (PARTITION BY list_id ORDER BY position, item_id) AS n
					  FROM user_list_items WHERE list_id IN (:ids)) x
					WHERE n <= :sample ORDER BY list_id, n
					""")
				.param("ids", lists.stream().map(Candidate::id).toList())
				.param("sample", SAMPLE)
				.query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
					.add(rs.getObject(2, UUID.class)))
				.list();
		}
		return out;
	}

}
