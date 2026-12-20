package com.hobbycenter.social.internal;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.digest.DigestSource;
import com.hobbycenter.social.internal.SocialDtos.ActivityView;
import com.hobbycenter.social.internal.SocialDtos.UserRef;

/**
 * Actividad de las personas que sigues (y amigos), agrupada por persona (ADR-083). Sale del
 * mismo feed que la app, así respeta la privacidad y los bloqueos.
 */
@Component
class SocialDigestSource implements DigestSource {

	/** Actividades revisadas como mucho (el feed se recorre hacia atrás hasta {@code since}). */
	private static final int MAX_SCAN = 200;

	private final ActivityService activities;

	private final com.hobbycenter.identity.UserDirectory users;

	SocialDigestSource(ActivityService activities, com.hobbycenter.identity.UserDirectory users) {
		this.activities = activities;
		this.users = users;
	}

	@Override
	public int order() {
		return 20;
	}

	@Override
	public Optional<DigestSection> section(UUID userId, Instant since, String language, int limit) {
		Map<String, Integer> counts = new LinkedHashMap<>();
		Map<String, UserRef> people = new LinkedHashMap<>();
		UUID cursor = null;
		int scanned = 0;
		String self = users.byId(userId).map(com.hobbycenter.identity.UserDirectory.PublicUser::username).orElse(null);
		outer: while (scanned < MAX_SCAN) {
			SocialDtos.ActivityPage page = activities.feed(userId, ActivityService.Scope.FRIENDS, null, cursor, 50);
			for (ActivityView a : page.content()) {
				scanned++;
				if (!a.createdAt().isAfter(since)) {
					break outer;
				}
				if (a.actor().username().equals(self)) {
					continue;
				}
				people.putIfAbsent(a.actor().username(), a.actor());
				counts.merge(a.actor().username(), a.groupCount(), Integer::sum);
			}
			if (page.nextCursor() == null) {
				break;
			}
			cursor = UUID.fromString(page.nextCursor());
		}
		if (counts.isEmpty()) {
			return Optional.empty();
		}
		boolean en = "en".equals(language);
		List<DigestEntry> entries = counts.entrySet()
			.stream()
			.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
			.limit(limit)
			.map(e -> {
				UserRef u = people.get(e.getKey());
				String name = u.displayName() != null && !u.displayName().isBlank() ? u.displayName() : "@" + u.username();
				String detail = e.getValue() == 1 ? (en ? "1 update" : "1 novedad")
						: e.getValue() + (en ? " updates" : " novedades");
				return new DigestEntry(name, detail, "/u/" + u.username());
			})
			.toList();
		int total = counts.values().stream().mapToInt(Integer::intValue).sum();
		return Optional.of(new DigestSection("PEOPLE", en ? "People you follow" : "Personas que sigues", entries, total));
	}

}
