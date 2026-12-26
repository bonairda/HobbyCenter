package com.hobbycenter.community.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.community.CommunityEvents.JoinApproved;
import com.hobbycenter.community.CommunityEvents.JoinRequested;
import com.hobbycenter.community.CommunityEvents.PostReplied;
import com.hobbycenter.community.CommunityEvents.TopicCreated;
import com.hobbycenter.community.CommunityEvents.UserMentionedInPost;
import com.hobbycenter.community.internal.CommunityDtos.CommunityMemberView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityMembershipView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityPostView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityRequest;
import com.hobbycenter.community.internal.CommunityDtos.CommunitySummaryView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityUserRef;
import com.hobbycenter.community.internal.CommunityDtos.CommunityView;
import com.hobbycenter.community.internal.CommunityDtos.ForumPageView;
import com.hobbycenter.community.internal.CommunityDtos.ForumRequest;
import com.hobbycenter.community.internal.CommunityDtos.ForumView;
import com.hobbycenter.community.internal.CommunityDtos.MemberUpdateRequest;
import com.hobbycenter.community.internal.CommunityDtos.TopicSummaryView;
import com.hobbycenter.community.internal.CommunityDtos.TopicUpdateRequest;
import com.hobbycenter.community.internal.CommunityDtos.RecentTopicView;
import com.hobbycenter.community.internal.CommunityDtos.TopicView;
import com.hobbycenter.community.internal.CommunityDtos.SolutionView;
import com.hobbycenter.community.internal.CommunityDtos.VoteView;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Comunidades, membresía, foros, topics y posts (ADR-047).
 *
 * <p>Permisos: una comunidad pública la lee cualquiera; una privada, sus miembros activos.
 * Escribir (topics y respuestas) exige ser miembro activo; en un topic cerrado solo
 * responde quien modera. Moderan el dueño y los moderadores de la comunidad, y la
 * moderación de la plataforma ({@code moderation.report.manage}). Los expulsados no pueden
 * volver a entrar ni escribir.
 */
@Service
@Transactional
class CommunityService {

	static final String PLATFORM_MODERATE = "moderation.report.manage";

	static final String CREATE = "community.create";

	static final String MAX_OWNED = "community.max_owned";

	static final String MODULE = "COMMUNITY";

	static final int POSTS_PER_PAGE = 20;

	private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_.])@([A-Za-z0-9_.]{3,30})");

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final HobbyCatalog hobbies;

	private final com.hobbycenter.content.ItemCatalog items;

	private final EntitlementService entitlements;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final FileCatalog files;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	CommunityService(JdbcClient jdbc, com.hobbycenter.content.ItemCatalog items, UserDirectory users, SocialGraph graph, HobbyCatalog hobbies,
			EntitlementService entitlements, ApplicationEventPublisher events, Clock clock, FileCatalog files, com.hobbycenter.shared.safety.ContentGuard guard) {
		this.items = items;
		this.guard = guard;
		this.files = files;
		this.jdbc = jdbc;
		this.users = users;
		this.graph = graph;
		this.hobbies = hobbies;
		this.entitlements = entitlements;
		this.events = events;
		this.clock = clock;
	}

	// --- Modelo interno -----------------------------------------------------------------------

	record Community(UUID id, String slug, String name, String description, UUID hobbyId, String visibility,
			UUID ownerId, int memberCount, Instant createdAt, int version, UUID avatarFileId, UUID bannerFileId, String section) {

		boolean isPublic() {
			return "PUBLIC".equals(visibility);
		}

	}

	record Member(String role, String status) {

		boolean active() {
			return "ACTIVE".equals(status);
		}

		boolean moderator() {
			return active() && ("OWNER".equals(role) || "MODERATOR".equals(role));
		}

	}

	record Topic(UUID id, UUID forumId, UUID communityId, UUID authorId, String title, boolean pinned, boolean locked,
			int postCount, Instant lastPostAt, Instant createdAt, int score, UUID solutionPostId) {
	}

	record Post(UUID id, UUID topicId, UUID authorId, String body, UUID replyToId, Instant editedAt, Instant createdAt,
			Instant deletedAt, int score) {
	}

	/** Permisos del visitante en una comunidad. */
	record Access(Community community, Member member, boolean platformModerator) {

		boolean canRead() {
			return community.isPublic() || (member != null && member.active()) || platformModerator;
		}

		boolean canPost() {
			return member != null && member.active();
		}

		boolean canModerate() {
			return (member != null && member.moderator()) || platformModerator;
		}

		boolean owner() {
			return member != null && member.active() && "OWNER".equals(member.role());
		}

	}

	// --- Comunidades -------------------------------------------------------------------------

	@Transactional(readOnly = true)
	PageResponse<CommunitySummaryView> search(String hobby, String section, String q, int page, int size) {
		int p = Math.max(0, page);
		int s = Math.clamp(size, 1, 50);
		boolean general = HobbyCount.GENERAL.equals(hobby);
		UUID hobbyId = general || hobby == null || hobby.isBlank() ? null
				: hobbies.activeHobby(hobby).map(HobbySummary::id).orElse(new UUID(0L, 0L));
		boolean bySection = section != null && !section.isBlank();
		String like = SearchText.tsQuery(q);
		String where = " WHERE deleted_at IS NULL" + (general ? " AND hobby_id IS NULL" : hobbyId != null ? " AND hobby_id = :hobby" : "")
				+ (bySection ? " AND section = :section" : "")
				+ (like != null ? " AND search_vector @@ to_tsquery('simple', hc_unaccent(:q))" : "");
		var countQuery = jdbc.sql("SELECT count(*) FROM communities" + where);
		var listQuery = jdbc.sql("SELECT * FROM communities" + where
				+ " ORDER BY member_count DESC, created_at DESC LIMIT :limit OFFSET :offset");
		if (hobbyId != null) {
			countQuery = countQuery.param("hobby", hobbyId);
			listQuery = listQuery.param("hobby", hobbyId);
		}
		if (bySection) {
			countQuery = countQuery.param("section", section);
			listQuery = listQuery.param("section", section);
		}
		if (like != null) {
			countQuery = countQuery.param("q", like);
			listQuery = listQuery.param("q", like);
		}
		long total = countQuery.query(Long.class).single();
		List<Community> rows = listQuery.param("limit", s).param("offset", p * s).query(this::mapCommunity).list();
		return new PageResponse<>(summaries(rows), p, s, total, (int) Math.ceil((double) total / s));
	}

	/** Los temas con actividad más reciente de las comunidades que esta persona puede leer (ADR-176). */
	@Transactional(readOnly = true)
	List<RecentTopicView> recentTopics(UUID viewer, String hobby, String section, String community, int limit) {
		boolean general = HobbyCount.GENERAL.equals(hobby);
		UUID hobbyId = general || hobby == null || hobby.isBlank() ? null
				: hobbies.activeHobby(hobby).map(HobbySummary::id).orElse(new UUID(0L, 0L));
		boolean bySection = section != null && !section.isBlank();
		boolean byCommunity = community != null && !community.isBlank();
		var query = jdbc.sql("""
				SELECT t.*, c.slug AS community_slug, c.name AS community_name
				FROM topics t JOIN communities c ON c.id = t.community_id AND c.deleted_at IS NULL
				JOIN forums f ON f.id = t.forum_id AND f.deleted_at IS NULL
				WHERE t.deleted_at IS NULL
				  AND (c.visibility = 'PUBLIC' OR EXISTS (
				       SELECT 1 FROM community_members m
				       WHERE m.community_id = c.id AND m.user_id = :viewer AND m.status = 'ACTIVE'))
				""" + (general ? " AND c.hobby_id IS NULL" : hobbyId != null ? " AND c.hobby_id = :hobby" : "") + (bySection ? " AND c.section = :section" : "") + (byCommunity ? " AND c.slug = :community" : "")
				+ " ORDER BY t.last_post_at DESC LIMIT :limit")
			.param("viewer", viewer == null ? new UUID(0L, 0L) : viewer)
			.param("limit", Math.clamp(limit, 1, 20));
		if (hobbyId != null) {
			query = query.param("hobby", hobbyId);
		}
		if (bySection) {
			query = query.param("section", section);
		}
		if (byCommunity) {
			query = query.param("community", community);
		}
		record Row(Topic topic, String slug, String name) {
		}
		List<Row> rows = query
			.query((rs, n) -> new Row(mapTopic(rs, n), rs.getString("community_slug"), rs.getString("community_name")))
			.list();
		Map<UUID, String> excerpts = excerpts(rows.stream().map(r -> r.topic().id()).toList());
		Map<UUID, PublicUser> authors = users.byIds(rows.stream().map(r -> r.topic().authorId()).toList());
		return rows.stream()
			.map(r -> new RecentTopicView(r.topic().id(), r.topic().title(), r.slug(), r.name(),
					userRef(authors.get(r.topic().authorId())), Math.max(0, r.topic().postCount() - 1),
					r.topic().lastPostAt(), excerpts.get(r.topic().id())))
			.toList();
	}

	@Transactional(readOnly = true)
	List<CommunitySummaryView> mine(UUID userId) {
		List<Community> rows = jdbc.sql("""
				SELECT c.* FROM communities c JOIN community_members m ON m.community_id = c.id
				WHERE m.user_id = :u AND m.status IN ('ACTIVE', 'PENDING') AND c.deleted_at IS NULL
				ORDER BY c.name
				""").param("u", userId).query(this::mapCommunity).list();
		return summaries(rows);
	}

	CommunityView create(UUID userId, CommunityRequest r) {
		entitlements.require(userId, CREATE);
		long owned = jdbc.sql("SELECT count(*) FROM communities WHERE owner_id = :u AND deleted_at IS NULL")
			.param("u", userId)
			.query(Long.class)
			.single();
		entitlements.requireBelowLimit(userId, MAX_OWNED, owned);
		String name = required(r.name(), "name", 80);
		String description = optional(r.description(), "description", 2000);
		String visibility = visibility(r.visibility());
		UUID hobbyId = null;
		String section = null;
		if (r.hobby() != null && !r.hobby().isBlank()) {
			HobbySummary hobby = hobbies.activeHobby(r.hobby()).orElseThrow(() -> ApiException.notFound("Hobby"));
			if (!hobby.moduleEnabled(MODULE)) {
				throw ApiException.unprocessable("module-disabled", "Communities are not enabled for this hobby");
			}
			hobbyId = hobby.id();
			section = items.requireSection(hobbyId, r.section());
		}
		String slug = uniqueSlug(r.slug() != null && !r.slug().isBlank() ? r.slug() : name);
		UUID id = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("""
				INSERT INTO communities (id, slug, name, description, hobby_id, section, visibility, owner_id, member_count,
				  created_at, updated_at, created_by, updated_by)
				VALUES (:id, :slug, :name, :desc, :hobby, :section, :vis, :u, 1, :now, :now, :u, :u)
				""")
			.param("id", id)
			.param("slug", slug)
			.param("name", name)
			.param("desc", description)
			.param("hobby", hobbyId)
			.param("section", section)
			.param("vis", visibility)
			.param("u", userId)
			.param("now", Timestamp.from(now))
			.update();
		jdbc.sql("INSERT INTO community_members (community_id, user_id, role, status, joined_at) VALUES (:c, :u, 'OWNER', 'ACTIVE', :now)")
			.param("c", id)
			.param("u", userId)
			.param("now", Timestamp.from(now))
			.update();
		insertForum(id, "General", null, 0, userId);
		return view(slug, userId);
	}

	@Transactional(readOnly = true)
	CommunityView view(String slug, UUID viewer) {
		Access access = access(community(slug), viewer);
		Community c = access.community();
		List<ForumView> forums = access.canRead() ? forums(c.id()) : List.of();
		PublicUser owner = users.byId(c.ownerId()).orElse(null);
		Optional<HobbySummary> hobby = hobby(c.hobbyId());
		return new CommunityView(c.id(), c.slug(), c.name(), c.description(), hobby.map(HobbySummary::slug).orElse(null),
				hobby.map(h -> I18n.resolve(h.name())).orElse(null), c.visibility(), c.memberCount(), userRef(owner),
				membership(access.member()), forums, access.canRead(), access.canPost(), access.canModerate(),
				access.owner(), c.createdAt(), c.version(), FileCatalog.url(c.avatarFileId()),
				FileCatalog.url(c.bannerFileId()));
	}

	CommunityView update(String slug, UUID viewer, CommunityRequest r, Integer expectedVersion) {
		Access access = access(community(slug), viewer);
		if (!access.owner() && !access.platformModerator()) {
			throw ApiException.forbidden("forbidden", "Only the owner can edit the community");
		}
		Community c = access.community();
		if (expectedVersion != null && expectedVersion != c.version()) {
			throw ApiException.conflict("version-conflict", "The resource was modified by someone else");
		}
		UUID avatar = image(c.avatarFileId(), r.avatarFileId(), r.removeAvatar(), FilePurpose.AVATAR, viewer);
		UUID banner = image(c.bannerFileId(), r.bannerFileId(), r.removeBanner(), FilePurpose.BANNER, viewer);
		jdbc.sql("""
				UPDATE communities SET name = :name, description = :desc, visibility = :vis, avatar_file_id = :avatar,
				  banner_file_id = :banner,
				  updated_at = :now, updated_by = :u, version = version + 1 WHERE id = :id
				""")
			.param("avatar", avatar)
			.param("banner", banner)
			.param("name", r.name() == null ? c.name() : required(r.name(), "name", 80))
			.param("desc", r.description() == null ? c.description() : optional(r.description(), "description", 2000))
			.param("vis", r.visibility() == null ? c.visibility() : visibility(r.visibility()))
			.param("now", Timestamp.from(clock.instant()))
			.param("u", viewer)
			.param("id", c.id())
			.update();
		return view(slug, viewer);
	}

	/**
	 * Imagen nueva de la comunidad: la actual, ninguna (quitar) o una subida por quien edita
	 * con el propósito indicado.
	 */
	private UUID image(UUID current, UUID requested, Boolean remove, FilePurpose purpose, UUID viewer) {
		if (Boolean.TRUE.equals(remove)) {
			return null;
		}
		if (requested == null || requested.equals(current)) {
			return current;
		}
		return files.find(requested)
			.filter(f -> f.purpose() == purpose && f.publicFile() && f.ownerId().equals(viewer))
			.map(FileCatalog.StoredFile::id)
			.orElseThrow(() -> ApiException.badRequest("invalid-file",
					"The file cannot be used as the community " + purpose.name().toLowerCase(Locale.ROOT)));
	}

	void delete(String slug, UUID viewer) {
		Access access = access(community(slug), viewer);
		if (!access.owner() && !access.platformModerator()) {
			throw ApiException.forbidden("forbidden", "Only the owner can delete the community");
		}
		jdbc.sql("UPDATE communities SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", access.community().id())
			.update();
	}

	// --- Membresía -------------------------------------------------------------------------

	/** Pública: entra al momento; privada: queda pendiente de aprobación. */
	CommunityMembershipView join(String slug, UUID userId) {
		Community c = community(slug);
		Member current = member(c.id(), userId);
		if (current != null) {
			if ("BANNED".equals(current.status())) {
				throw ApiException.forbidden("community-banned", "You were banned from this community");
			}
			return membership(current);
		}
		String status = c.isPublic() ? "ACTIVE" : "PENDING";
		jdbc.sql("INSERT INTO community_members (community_id, user_id, role, status, joined_at) VALUES (:c, :u, 'MEMBER', :s, :now)")
			.param("c", c.id())
			.param("u", userId)
			.param("s", status)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		recount(c.id());
		if (!c.isPublic()) {
			events.publishEvent(new JoinRequested(c.id(), c.slug(), c.name(), userId, moderatorIds(c.id())));
		}
		return new CommunityMembershipView("MEMBER", status);
	}

	void leave(String slug, UUID userId) {
		Community c = community(slug);
		Member m = member(c.id(), userId);
		if (m == null || "BANNED".equals(m.status())) {
			return;
		}
		if ("OWNER".equals(m.role())) {
			throw ApiException.unprocessable("owner-cannot-leave", "The owner cannot leave the community");
		}
		jdbc.sql("DELETE FROM community_members WHERE community_id = :c AND user_id = :u")
			.param("c", c.id())
			.param("u", userId)
			.update();
		recount(c.id());
	}

	/** Miembros por estado: ACTIVE si se puede leer; PENDING y BANNED solo quien modera. */
	@Transactional(readOnly = true)
	List<CommunityMemberView> members(String slug, UUID viewer, String status) {
		Access access = access(community(slug), viewer);
		String st = status == null || status.isBlank() ? "ACTIVE" : status;
		if (!List.of("ACTIVE", "PENDING", "BANNED").contains(st)) {
			throw ApiException.badRequest("validation", "status: ACTIVE, PENDING or BANNED");
		}
		if (!access.canRead() || (!"ACTIVE".equals(st) && !access.canModerate())) {
			throw ApiException.forbidden("private-content", "You cannot see these members");
		}
		List<Object[]> rows = jdbc.sql("""
				SELECT user_id, role, status, joined_at FROM community_members WHERE community_id = :c AND status = :s
				ORDER BY CASE role WHEN 'OWNER' THEN 0 WHEN 'MODERATOR' THEN 1 ELSE 2 END, joined_at
				""")
			.param("c", access.community().id())
			.param("s", st)
			.query((rs, n) -> new Object[] { rs.getObject("user_id", UUID.class), rs.getString("role"),
					rs.getString("status"), rs.getTimestamp("joined_at").toInstant() })
			.list();
		Map<UUID, PublicUser> people = users.byIds(rows.stream().map(r -> (UUID) r[0]).toList());
		List<CommunityMemberView> result = new ArrayList<>();
		for (Object[] r : rows) {
			PublicUser u = people.get((UUID) r[0]);
			if (u != null) {
				result.add(new CommunityMemberView(userRef(u), (String) r[1], (String) r[2], (Instant) r[3]));
			}
		}
		return result;
	}

	/**
	 * Moderar un miembro: aprobar o readmitir ({@code ACTIVE}), expulsar ({@code BANNED});
	 * cambiar el rol (MEMBER/MODERATOR) solo el dueño. Al dueño no se le toca.
	 */
	CommunityMemberView updateMember(String slug, String username, UUID viewer, MemberUpdateRequest r) {
		Access access = access(community(slug), viewer);
		if (!access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot moderate this community");
		}
		Community c = access.community();
		PublicUser target = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		Member m = member(c.id(), target.id());
		if ("OWNER".equals(m == null ? null : m.role())) {
			throw ApiException.unprocessable("cannot-moderate-owner", "The owner cannot be moderated");
		}
		String role = m == null ? "MEMBER" : m.role();
		String status = m == null ? null : m.status();
		if (r.role() != null) {
			if (!access.owner() && !access.platformModerator()) {
				throw ApiException.forbidden("forbidden", "Only the owner can change roles");
			}
			if (!List.of("MEMBER", "MODERATOR").contains(r.role())) {
				throw ApiException.badRequest("validation", "role: MEMBER or MODERATOR");
			}
			if (m == null) {
				throw ApiException.notFound("Member");
			}
			role = r.role();
		}
		if (r.status() != null) {
			if (!List.of("ACTIVE", "BANNED").contains(r.status())) {
				throw ApiException.badRequest("validation", "status: ACTIVE or BANNED");
			}
			if ("MODERATOR".equals(m == null ? null : m.role()) && !access.owner() && !access.platformModerator()) {
				throw ApiException.forbidden("forbidden", "Only the owner can moderate moderators");
			}
			status = r.status();
			if ("BANNED".equals(status)) {
				role = "MEMBER";
			}
		}
		if (status == null) {
			throw ApiException.notFound("Member");
		}
		boolean approved = m != null && "PENDING".equals(m.status()) && "ACTIVE".equals(status);
		jdbc.sql("""
				INSERT INTO community_members (community_id, user_id, role, status, joined_at) VALUES (:c, :u, :r, :s, :now)
				ON CONFLICT (community_id, user_id) DO UPDATE SET role = EXCLUDED.role, status = EXCLUDED.status
				""")
			.param("c", c.id())
			.param("u", target.id())
			.param("r", role)
			.param("s", status)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		recount(c.id());
		if (approved) {
			events.publishEvent(new JoinApproved(c.id(), c.slug(), c.name(), target.id(), viewer));
		}
		return new CommunityMemberView(userRef(target), role, status, clock.instant());
	}

	/** Quitar a un miembro o rechazar una solicitud (puede volver a pedir entrar). */
	void removeMember(String slug, String username, UUID viewer) {
		Access access = access(community(slug), viewer);
		if (!access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot moderate this community");
		}
		PublicUser target = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		Member m = member(access.community().id(), target.id());
		if (m == null) {
			return;
		}
		if ("OWNER".equals(m.role()) || ("MODERATOR".equals(m.role()) && !access.owner() && !access.platformModerator())) {
			throw ApiException.forbidden("forbidden", "You cannot remove this member");
		}
		jdbc.sql("DELETE FROM community_members WHERE community_id = :c AND user_id = :u")
			.param("c", access.community().id())
			.param("u", target.id())
			.update();
		recount(access.community().id());
	}

	// --- Foros -------------------------------------------------------------------------------

	ForumView createForum(String slug, UUID viewer, ForumRequest r) {
		Access access = moderate(community(slug), viewer);
		UUID id = insertForum(access.community().id(), required(r.name(), "name", 80),
				optional(r.description(), "description", 500), r.sortOrder() == null ? forums(access.community().id()).size()
						: r.sortOrder(), viewer);
		return forums(access.community().id()).stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
	}

	ForumView updateForum(UUID forumId, UUID viewer, ForumRequest r) {
		UUID communityId = forumCommunity(forumId);
		moderate(communityById(communityId), viewer);
		jdbc.sql("""
				UPDATE forums SET name = COALESCE(:name, name), description = :desc, sort_order = COALESCE(:sort, sort_order),
				  updated_at = :now, updated_by = :u WHERE id = :id
				""")
			.param("name", r.name() == null ? null : required(r.name(), "name", 80))
			.param("desc", optional(r.description(), "description", 500))
			.param("sort", r.sortOrder())
			.param("now", Timestamp.from(clock.instant()))
			.param("u", viewer)
			.param("id", forumId)
			.update();
		return forums(communityId).stream().filter(f -> f.id().equals(forumId)).findFirst().orElseThrow();
	}

	/** Reordena los foros: la lista debe tener exactamente los de la comunidad. */
	List<ForumView> reorderForums(String slug, UUID viewer, List<UUID> forumIds) {
		Access access = moderate(community(slug), viewer);
		UUID communityId = access.community().id();
		Set<UUID> current = new HashSet<>(forums(communityId).stream().map(ForumView::id).toList());
		if (forumIds == null || forumIds.size() != current.size() || !current.equals(new HashSet<>(forumIds))) {
			throw ApiException.badRequest("validation", "forumIds: all the forums of the community, once");
		}
		for (int i = 0; i < forumIds.size(); i++) {
			jdbc.sql("UPDATE forums SET sort_order = :s, updated_at = :now, updated_by = :u WHERE id = :id")
				.param("s", i)
				.param("now", Timestamp.from(clock.instant()))
				.param("u", viewer)
				.param("id", forumIds.get(i))
				.update();
		}
		return forums(communityId);
	}

	void deleteForum(UUID forumId, UUID viewer) {
		UUID communityId = forumCommunity(forumId);
		moderate(communityById(communityId), viewer);
		long topics = jdbc.sql("SELECT count(*) FROM topics WHERE forum_id = :f AND deleted_at IS NULL")
			.param("f", forumId)
			.query(Long.class)
			.single();
		if (topics > 0) {
			throw ApiException.unprocessable("forum-not-empty", "Move or delete the topics first");
		}
		jdbc.sql("UPDATE forums SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", forumId)
			.update();
	}

	@Transactional(readOnly = true)
	ForumPageView forumPage(UUID forumId, UUID viewer, int page, int size, String sort) {
		UUID communityId = forumCommunity(forumId);
		Access access = read(communityById(communityId), viewer);
		int p = Math.max(0, page);
		int s = Math.clamp(size, 1, 50);
		// Orden (ADR-079): activos (fijados primero), más votados, nuevos o sin respuesta
		String filter = "UNANSWERED".equals(sort) ? " AND post_count <= 1" : "";
		String order = switch (sort == null ? "ACTIVE" : sort) {
			case "TOP" -> "score DESC, last_post_at DESC";
			case "NEW", "UNANSWERED" -> "created_at DESC";
			default -> "pinned DESC, last_post_at DESC";
		};
		long total = jdbc.sql("SELECT count(*) FROM topics WHERE forum_id = :f AND deleted_at IS NULL" + filter)
			.param("f", forumId)
			.query(Long.class)
			.single();
		List<Topic> rows = jdbc.sql("SELECT * FROM topics WHERE forum_id = :f AND deleted_at IS NULL" + filter
				+ " ORDER BY " + order + " LIMIT :limit OFFSET :offset")
			.param("f", forumId).param("limit", s).param("offset", p * s).query(this::mapTopic).list();
		Map<UUID, String> excerpts = excerpts(rows.stream().map(Topic::id).toList());
		Map<UUID, PublicUser> authors = users.byIds(rows.stream().map(Topic::authorId).toList());
		Map<UUID, Instant> reads = reads(viewer, rows.stream().map(Topic::id).toList());
		// Sin sesión no hay marcas; con sesión, no leído si hay posts posteriores a lo visto
		List<TopicSummaryView> topics = rows.stream()
			.map(t -> new TopicSummaryView(t.id(), t.title(), userRef(authors.get(t.authorId())), t.pinned(), t.locked(),
					Math.max(0, t.postCount() - 1), t.lastPostAt(), t.createdAt(),
					viewer != null && (reads.get(t.id()) == null || reads.get(t.id()).isBefore(t.lastPostAt())),
					t.score(), t.solutionPostId() != null, excerpts.get(t.id())))
			.toList();
		ForumView forum = forums(communityId).stream()
			.filter(f -> f.id().equals(forumId))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Forum"));
		return new ForumPageView(forum, summaries(List.of(access.community())).getFirst(), topics, p, total,
				access.canPost());
	}

	// --- Topics y posts ---------------------------------------------------------------------

	UUID createTopic(UUID forumId, UUID viewer, String title, String body) {
		UUID communityId = forumCommunity(forumId);
		Access access = write(communityById(communityId), viewer);
		String t = required(title, "title", 200);
		String text = required(body, "body", 10_000);
		guard.check(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.POST, t + "\n" + text);
		UUID topicId = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("""
				INSERT INTO topics (id, forum_id, community_id, author_id, title, post_count, last_post_at, created_at,
				  updated_at, created_by, updated_by)
				VALUES (:id, :f, :c, :u, :t, 0, :now, :now, :now, :u, :u)
				""")
			.param("id", topicId)
			.param("f", forumId)
			.param("c", communityId)
			.param("u", viewer)
			.param("t", t)
			.param("now", Timestamp.from(now))
			.update();
		Community c = access.community();
		UUID postId = insertPost(topicId, viewer, text, null, now);
		guard.published(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.POST, postId, t + "\n" + text);
		events.publishEvent(new TopicCreated(topicId, c.id(), c.slug(), c.name(), t, viewer, c.isPublic()));
		mentions(text, viewer, postId, topicId, t, c);
		return topicId;
	}

	/** Además marca como leído hasta el último post de la página vista. */
	TopicView topicPage(UUID topicId, UUID viewer, Integer page) {
		Topic t = topic(topicId);
		Access access = read(communityById(t.communityId()), viewer);
		long total = jdbc.sql("SELECT count(*) FROM posts WHERE topic_id = :t").param("t", topicId).query(Long.class).single();
		int totalPages = (int) Math.max(1, Math.ceil((double) total / POSTS_PER_PAGE));
		// Sin página: la última (donde están las respuestas nuevas)
		int p = page == null ? totalPages - 1 : Math.clamp(page, 0, totalPages - 1);
		List<Post> rows = jdbc.sql("SELECT * FROM posts WHERE topic_id = :t ORDER BY id LIMIT :limit OFFSET :offset")
			.param("t", topicId)
			.param("limit", POSTS_PER_PAGE)
			.param("offset", p * POSTS_PER_PAGE)
			.query(this::mapPost)
			.list();
		Set<UUID> authorIds = new HashSet<>();
		rows.forEach(r -> authorIds.add(r.authorId()));
		Map<UUID, UUID> quotedAuthors = new java.util.HashMap<>();
		List<UUID> replyIds = rows.stream().map(Post::replyToId).filter(java.util.Objects::nonNull).toList();
		if (!replyIds.isEmpty()) {
			jdbc.sql("SELECT id, author_id FROM posts WHERE id IN (:ids)")
				.param("ids", replyIds)
				.query((rs, n) -> quotedAuthors.put(rs.getObject("id", UUID.class), rs.getObject("author_id", UUID.class)))
				.list();
			authorIds.addAll(quotedAuthors.values());
		}
		authorIds.add(t.authorId());
		Map<UUID, PublicUser> people = users.byIds(authorIds);
		Set<UUID> blocked = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		Map<UUID, Integer> myVotes = new java.util.HashMap<>();
		if (viewer != null && !rows.isEmpty()) {
			jdbc.sql("SELECT post_id, value FROM post_votes WHERE user_id = :u AND post_id IN (:ids)")
				.param("u", viewer)
				.param("ids", rows.stream().map(Post::id).toList())
				.query((rs, n) -> myVotes.put(rs.getObject("post_id", UUID.class), rs.getInt("value")))
				.list();
		}
		List<CommunityPostView> posts = rows.stream().map(r -> {
			boolean deleted = r.deletedAt() != null;
			boolean hidden = !deleted && blocked.contains(r.authorId());
			boolean mine = r.authorId().equals(viewer);
			PublicUser quoted = r.replyToId() == null ? null : people.get(quotedAuthors.get(r.replyToId()));
			return new CommunityPostView(r.id(), deleted ? null : userRef(people.get(r.authorId())),
					deleted || hidden ? null : r.body(), r.replyToId(), quoted == null ? null : quoted.username(),
					r.createdAt(), r.editedAt(), deleted, hidden, !deleted && mine,
					!deleted && (mine || access.canModerate()), r.score(), myVotes.getOrDefault(r.id(), 0),
					!deleted && !mine && access.canPost(), r.id().equals(t.solutionPostId()));
		}).toList();
		ForumView forum = forums(t.communityId()).stream()
			.filter(f -> f.id().equals(t.forumId()))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Forum"));
		boolean canReply = access.canPost() && (!t.locked() || access.canModerate());
		UUID firstUnread = null;
		if (viewer != null && !rows.isEmpty()) {
			Instant readAt = reads(viewer, List.of(topicId)).get(topicId);
			if (readAt != null) {
				firstUnread = rows.stream()
					.filter(r -> r.createdAt().isAfter(readAt) && !r.authorId().equals(viewer))
					.map(Post::id)
					.findFirst()
					.orElse(null);
			}
			jdbc.sql("""
					INSERT INTO community_topic_reads (user_id, topic_id, read_at) VALUES (:u, :t, :at)
					ON CONFLICT (user_id, topic_id) DO UPDATE
					  SET read_at = GREATEST(community_topic_reads.read_at, EXCLUDED.read_at)
					""")
				.param("u", viewer)
				.param("t", topicId)
				.param("at", Timestamp.from(rows.getLast().createdAt()))
				.update();
		}
		return new TopicView(t.id(), t.title(), userRef(people.get(t.authorId())), t.pinned(), t.locked(), forum,
				summaries(List.of(access.community())).getFirst(), posts, p, totalPages, canReply, access.canModerate(),
				t.authorId().equals(viewer) || access.canModerate(), firstUnread, t.score(), solution(t, blocked),
				viewer != null && (t.authorId().equals(viewer) || access.canModerate()));
	}

	// --- Votos y solución (ADR-079) ------------------------------------------------------------

	/** Votar un mensaje: a favor, en contra o quitar el voto. No se vota lo propio. */
	VoteView vote(UUID postId, UUID viewer, int value) {
		if (value < -1 || value > 1) {
			throw ApiException.badRequest("validation", "value: -1, 0 or 1");
		}
		Post p = post(postId);
		if (p.deletedAt() != null) {
			throw ApiException.notFound("Post");
		}
		Topic t = topic(p.topicId());
		write(communityById(t.communityId()), viewer);
		if (p.authorId().equals(viewer)) {
			throw ApiException.unprocessable("own-post", "You can't vote your own post");
		}
		if (value == 0) {
			jdbc.sql("DELETE FROM post_votes WHERE post_id = :p AND user_id = :u").param("p", postId).param("u", viewer).update();
		}
		else {
			jdbc.sql("""
					INSERT INTO post_votes (post_id, user_id, value) VALUES (:p, :u, :v)
					ON CONFLICT (post_id, user_id) DO UPDATE SET value = EXCLUDED.value, created_at = now()
					""").param("p", postId).param("u", viewer).param("v", value).update();
		}
		jdbc.sql("SELECT id FROM posts WHERE id = :p FOR NO KEY UPDATE").param("p", postId).query(UUID.class).single();
		int score = jdbc.sql("SELECT coalesce(sum(value), 0) FROM post_votes WHERE post_id = :p")
			.param("p", postId)
			.query(Integer.class)
			.single();
		jdbc.sql("UPDATE posts SET score = :s WHERE id = :p").param("s", score).param("p", postId).update();
		// El voto del primer mensaje es la puntuación del tema
		jdbc.sql("""
				UPDATE topics SET score = :s
				WHERE id = :t AND :p = (SELECT id FROM posts WHERE topic_id = :t ORDER BY id LIMIT 1)
				""").param("s", score).param("t", t.id()).param("p", postId).update();
		return new VoteView(score, value);
	}

	/** El autor del tema o moderación marca qué respuesta lo resuelve (o la quita). */
	void setSolution(UUID topicId, UUID viewer, UUID postId) {
		Topic t = topic(topicId);
		Access access = read(communityById(t.communityId()), viewer);
		if (!t.authorId().equals(viewer) && !access.canModerate()) {
			throw ApiException.forbidden("forbidden", "Only the topic author or moderators can mark the solution");
		}
		if (postId != null) {
			Post p = post(postId);
			UUID first = jdbc.sql("SELECT id FROM posts WHERE topic_id = :t ORDER BY id LIMIT 1")
				.param("t", topicId)
				.query(UUID.class)
				.single();
			if (!p.topicId().equals(topicId) || p.deletedAt() != null || p.id().equals(first)) {
				throw ApiException.unprocessable("invalid-solution", "Pick a reply of this topic");
			}
		}
		jdbc.sql("UPDATE topics SET solution_post_id = :p WHERE id = :t").param("p", postId).param("t", topicId).update();
	}

	private SolutionView solution(Topic t, Set<UUID> blocked) {
		if (t.solutionPostId() == null) {
			return null;
		}
		Post p = post(t.solutionPostId());
		if (p.deletedAt() != null || blocked.contains(p.authorId())) {
			return null;
		}
		long before = jdbc.sql("SELECT count(*) FROM posts WHERE topic_id = :t AND id <= :p")
			.param("t", t.id())
			.param("p", p.id())
			.query(Long.class)
			.single();
		String body = Spoilers.hide(p.body());
		return new SolutionView(p.id(), userRef(users.byIds(List.of(p.authorId())).get(p.authorId())),
				body.length() > 280 ? body.substring(0, 280) + "…" : body, (int) ((before - 1) / POSTS_PER_PAGE));
	}

	/** Primeras líneas del primer mensaje de cada tema (lista de temas). */
	private Map<UUID, String> excerpts(List<UUID> topicIds) {
		Map<UUID, String> out = new java.util.HashMap<>();
		if (topicIds.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT DISTINCT ON (topic_id) topic_id, body, deleted_at FROM posts WHERE topic_id IN (:ids)
				ORDER BY topic_id, id
				""").param("ids", topicIds).query((rs, n) -> {
			if (rs.getTimestamp("deleted_at") == null) {
				String body = Spoilers.hide(rs.getString("body")).replaceAll("\\s+", " ").strip();
				out.put(rs.getObject("topic_id", UUID.class), body.length() > 160 ? body.substring(0, 160) + "…" : body);
			}
			return null;
		}).list();
		return out;
	}

	void updateTopic(UUID topicId, UUID viewer, TopicUpdateRequest r) {
		Topic t = topic(topicId);
		Access access = read(communityById(t.communityId()), viewer);
		boolean author = t.authorId().equals(viewer) && access.canPost();
		if ((r.pinned() != null || r.locked() != null || r.forumId() != null) && !access.canModerate()) {
			throw ApiException.forbidden("forbidden", "Only moderators can pin, lock or move topics");
		}
		if (r.forumId() != null && !t.communityId().equals(forumCommunity(r.forumId()))) {
			throw ApiException.badRequest("validation", "forumId: a forum of the same community");
		}
		if (r.title() != null && !author && !access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot edit this topic");
		}
		jdbc.sql("""
				UPDATE topics SET title = COALESCE(:title, title), pinned = COALESCE(:pinned, pinned),
				  locked = COALESCE(:locked, locked), forum_id = COALESCE(:forum, forum_id), updated_at = :now,
				  updated_by = :u WHERE id = :id
				""")
			.param("forum", r.forumId())
			.param("title", r.title() == null ? null : required(r.title(), "title", 200))
			.param("pinned", r.pinned())
			.param("locked", r.locked())
			.param("now", Timestamp.from(clock.instant()))
			.param("u", viewer)
			.param("id", topicId)
			.update();
	}

	/** El autor borra su topic si nadie ha respondido; quien modera, siempre. */
	void deleteTopic(UUID topicId, UUID viewer) {
		Topic t = topic(topicId);
		Access access = read(communityById(t.communityId()), viewer);
		boolean author = t.authorId().equals(viewer) && t.postCount() <= 1;
		if (!author && !access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot delete this topic");
		}
		jdbc.sql("UPDATE topics SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", topicId)
			.update();
	}

	UUID reply(UUID topicId, UUID viewer, String body, UUID replyToId) {
		Topic t = topic(topicId);
		Access access = write(communityById(t.communityId()), viewer);
		if (t.locked() && !access.canModerate()) {
			throw ApiException.unprocessable("topic-locked", "The topic is locked");
		}
		String text = required(body, "body", 10_000);
		guard.check(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.POST, text);
		UUID quotedAuthor = null;
		if (replyToId != null) {
			Post quoted = jdbc.sql("SELECT * FROM posts WHERE id = :id AND topic_id = :t")
				.param("id", replyToId)
				.param("t", topicId)
				.query(this::mapPost)
				.optional()
				.orElseThrow(() -> ApiException.badRequest("validation", "replyToId: unknown post in this topic"));
			quotedAuthor = quoted.authorId();
		}
		UUID postId = insertPost(topicId, viewer, text, replyToId, clock.instant());
		guard.published(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.POST, postId, text);
		Community c = access.community();
		Set<UUID> mentioned = mentions(text, viewer, postId, topicId, t.title(), c);
		events.publishEvent(new PostReplied(postId, topicId, t.title(), c.slug(), viewer, t.authorId(), quotedAuthor,
				mentioned));
		return postId;
	}

	void editPost(UUID postId, UUID viewer, String body) {
		Post p = post(postId);
		if (!p.authorId().equals(viewer) || p.deletedAt() != null) {
			throw ApiException.forbidden("forbidden", "You can only edit your own posts");
		}
		Topic t = topic(p.topicId());
		write(communityById(t.communityId()), viewer);
		jdbc.sql("UPDATE posts SET body = :b, edited_at = :now, updated_at = :now, updated_by = :u, version = version + 1 WHERE id = :id")
			.param("b", required(body, "body", 10_000))
			.param("now", Timestamp.from(clock.instant()))
			.param("u", viewer)
			.param("id", postId)
			.update();
	}

	void deletePost(UUID postId, UUID viewer) {
		Post p = post(postId);
		Topic t = topic(p.topicId());
		Access access = read(communityById(t.communityId()), viewer);
		if (!p.authorId().equals(viewer) && !access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot delete this post");
		}
		jdbc.sql("UPDATE posts SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", postId)
			.update();
	}

	// --- Para CommunityCatalog --------------------------------------------------------------

	/** Borrado de un post por moderación de la plataforma (desde un reporte). */
	boolean removePost(UUID postId) {
		return jdbc.sql("UPDATE posts SET deleted_at = :now WHERE id = :id AND deleted_at IS NULL")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", postId)
			.update() > 0;
	}

	private Map<UUID, Instant> reads(UUID viewer, List<UUID> topicIds) {
		Map<UUID, Instant> result = new java.util.HashMap<>();
		if (viewer == null || topicIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT topic_id, read_at FROM community_topic_reads WHERE user_id = :u AND topic_id IN (:ids)")
			.param("u", viewer)
			.param("ids", topicIds)
			.query((rs, n) -> result.put(rs.getObject("topic_id", UUID.class), rs.getTimestamp("read_at").toInstant()))
			.list();
		return result;
	}

	@Transactional(readOnly = true)
	Optional<Object[]> postForViewer(UUID postId, UUID viewer) {
		Optional<Post> p = jdbc.sql("SELECT * FROM posts WHERE id = :id AND deleted_at IS NULL")
			.param("id", postId)
			.query(this::mapPost)
			.optional();
		if (p.isEmpty()) {
			return Optional.empty();
		}
		Optional<Topic> t = jdbc.sql("SELECT * FROM topics WHERE id = :id AND deleted_at IS NULL")
			.param("id", p.get().topicId())
			.query(this::mapTopic)
			.optional();
		if (t.isEmpty()) {
			return Optional.empty();
		}
		Optional<Community> c = jdbc.sql("SELECT * FROM communities WHERE id = :id AND deleted_at IS NULL")
			.param("id", t.get().communityId())
			.query(this::mapCommunity)
			.optional();
		if (c.isEmpty() || !access(c.get(), viewer).canRead()) {
			return Optional.empty();
		}
		return Optional.of(new Object[] { p.get(), t.get(), c.get() });
	}

	// --- Internos -------------------------------------------------------------------------------

	private Access access(Community c, UUID viewer) {
		return new Access(c, viewer == null ? null : member(c.id(), viewer),
				viewer != null && CurrentUser.hasAuthority(PLATFORM_MODERATE));
	}

	Access read(Community c, UUID viewer) {
		Access access = access(c, viewer);
		if (!access.canRead()) {
			throw ApiException.forbidden("private-content", "This community is private");
		}
		return access;
	}

	private Access write(Community c, UUID viewer) {
		Access access = read(c, viewer);
		if (!access.canPost()) {
			Member m = access.member();
			throw "BANNED".equals(m == null ? null : m.status())
					? ApiException.forbidden("community-banned", "You were banned from this community")
					: ApiException.forbidden("community-members-only", "Join the community to post");
		}
		return access;
	}

	private Access moderate(Community c, UUID viewer) {
		Access access = access(c, viewer);
		if (!access.canModerate()) {
			throw ApiException.forbidden("forbidden", "You cannot moderate this community");
		}
		return access;
	}

	/** Menciones @usuario: avisan a quien puede leer la comunidad y no tiene bloqueo con el autor. */
	private Set<UUID> mentions(String text, UUID author, UUID postId, UUID topicId, String title, Community c) {
		Set<String> names = new LinkedHashSet<>();
		Matcher m = MENTION.matcher(text);
		while (m.find() && names.size() < 10) {
			names.add(m.group(1).replaceAll("\\.+$", "").toLowerCase(Locale.ROOT));
		}
		Set<UUID> blocked = graph.blockedEitherWay(author);
		Set<UUID> mentioned = new LinkedHashSet<>();
		for (String name : names) {
			users.byUsername(name)
				.filter(u -> !u.id().equals(author) && !blocked.contains(u.id()))
				.filter(u -> c.isPublic() || Optional.ofNullable(member(c.id(), u.id())).map(Member::active).orElse(false))
				.ifPresent(u -> {
					mentioned.add(u.id());
					events.publishEvent(new UserMentionedInPost(u.id(), author, postId, topicId, title, c.slug()));
				});
		}
		return mentioned;
	}

	private UUID insertPost(UUID topicId, UUID author, String body, UUID replyTo, Instant now) {
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO posts (id, topic_id, author_id, body, reply_to_id, created_at, updated_at, created_by, updated_by)
				VALUES (:id, :t, :u, :b, :r, :now, :now, :u, :u)
				""")
			.param("id", id)
			.param("t", topicId)
			.param("u", author)
			.param("b", body)
			.param("r", replyTo)
			.param("now", Timestamp.from(now))
			.update();
		jdbc.sql("UPDATE topics SET post_count = post_count + 1, last_post_at = :now WHERE id = :t")
			.param("t", topicId)
			.param("now", Timestamp.from(now))
			.update();
		// Lo propio cuenta como leído
		jdbc.sql("""
				INSERT INTO community_topic_reads (user_id, topic_id, read_at) VALUES (:u, :t, :now)
				ON CONFLICT (user_id, topic_id) DO UPDATE SET read_at = GREATEST(community_topic_reads.read_at, EXCLUDED.read_at)
				""")
			.param("u", author)
			.param("t", topicId)
			.param("now", Timestamp.from(now))
			.update();
		return id;
	}

	private UUID insertForum(UUID communityId, String name, String description, int sortOrder, UUID userId) {
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO forums (id, community_id, name, description, sort_order, created_by, updated_by)
				VALUES (:id, :c, :n, :d, :s, :u, :u)
				""")
			.param("id", id)
			.param("c", communityId)
			.param("n", name)
			.param("d", description)
			.param("s", sortOrder)
			.param("u", userId)
			.update();
		return id;
	}

	private List<ForumView> forums(UUID communityId) {
		return jdbc.sql("""
				SELECT f.id, f.name, f.description, f.sort_order,
				  (SELECT count(*) FROM topics t WHERE t.forum_id = f.id AND t.deleted_at IS NULL) AS topics,
				  (SELECT max(t.last_post_at) FROM topics t WHERE t.forum_id = f.id AND t.deleted_at IS NULL) AS last_post
				FROM forums f WHERE f.community_id = :c AND f.deleted_at IS NULL ORDER BY f.sort_order, f.name
				""")
			.param("c", communityId)
			.query((rs, n) -> new ForumView(rs.getObject("id", UUID.class), rs.getString("name"),
					rs.getString("description"), rs.getInt("sort_order"), rs.getLong("topics"),
					rs.getTimestamp("last_post") == null ? null : rs.getTimestamp("last_post").toInstant()))
			.list();
	}

	private List<CommunitySummaryView> summaries(List<Community> rows) {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		List<CommunitySummaryView> result = new ArrayList<>();
		Map<UUID, TopicTotals> totals = topicTotals(rows.stream().map(Community::id).toList());
		Map<UUID, Member> members = new HashMap<>();
		if (viewer != null && !rows.isEmpty()) {
			jdbc.sql("SELECT community_id, role, status FROM community_members WHERE user_id = :u AND community_id IN (:c)")
				.param("u", viewer)
				.param("c", rows.stream().map(Community::id).toList())
				.query((rs, n) -> members.put(rs.getObject("community_id", UUID.class),
						new Member(rs.getString("role"), rs.getString("status"))))
				.list();
		}
		for (Community c : rows) {
			Optional<HobbySummary> hobby = hobby(c.hobbyId());
			Member member = members.get(c.id());
			TopicTotals topics = c.isPublic() || (member != null && member.active())
					? totals.getOrDefault(c.id(), TopicTotals.NONE) : TopicTotals.NONE;
			result.add(new CommunitySummaryView(c.id(), c.slug(), c.name(), c.description(),
					hobby.map(HobbySummary::slug).orElse(null), hobby.map(h -> I18n.resolve(h.name())).orElse(null),
					c.visibility(), c.memberCount(), membership(member), FileCatalog.thumbUrl(c.avatarFileId()), c.section(),
					FileCatalog.url(c.bannerFileId()), topics.count(), topics.lastPostAt()));
		}
		return result;
	}

	private record TopicTotals(long count, Instant lastPostAt) {

		static final TopicTotals NONE = new TopicTotals(0, null);

	}

	private Map<UUID, TopicTotals> topicTotals(List<UUID> communityIds) {
		Map<UUID, TopicTotals> out = new java.util.HashMap<>();
		if (!communityIds.isEmpty()) {
			jdbc.sql("""
					SELECT community_id, count(*), max(last_post_at) FROM topics
					WHERE community_id IN (:ids) AND deleted_at IS NULL GROUP BY community_id
					""")
				.param("ids", communityIds)
				.query((rs, n) -> out.put(rs.getObject(1, UUID.class),
						new TopicTotals(rs.getLong(2), rs.getTimestamp(3).toInstant())))
				.list();
		}
		return out;
	}

	private Optional<HobbySummary> hobby(UUID hobbyId) {
		return hobbyId == null ? Optional.empty()
				: hobbies.activeHobbies().stream().filter(h -> h.id().equals(hobbyId)).findFirst();
	}

	private List<UUID> moderatorIds(UUID communityId) {
		return jdbc.sql("SELECT user_id FROM community_members WHERE community_id = :c AND status = 'ACTIVE' AND role IN ('OWNER', 'MODERATOR')")
			.param("c", communityId)
			.query(UUID.class)
			.list();
	}

	/** Con la fila bloqueada antes de contar: si entran varias personas a la vez, nadie se queda sin contar (ADR-325). */
	private void recount(UUID communityId) {
		jdbc.sql("SELECT id FROM communities WHERE id = :c FOR NO KEY UPDATE").param("c", communityId).query(UUID.class).single();
		jdbc.sql("UPDATE communities SET member_count = (SELECT count(*) FROM community_members WHERE community_id = :c AND status = 'ACTIVE') WHERE id = :c")
			.param("c", communityId)
			.update();
	}

	Member member(UUID communityId, UUID userId) {
		return jdbc.sql("SELECT role, status FROM community_members WHERE community_id = :c AND user_id = :u")
			.param("c", communityId)
			.param("u", userId)
			.query((rs, n) -> new Member(rs.getString("role"), rs.getString("status")))
			.optional()
			.orElse(null);
	}

	Community community(String slug) {
		return jdbc.sql("SELECT * FROM communities WHERE slug = :s AND deleted_at IS NULL")
			.param("s", slug)
			.query(this::mapCommunity)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Community"));
	}

	private Community communityById(UUID id) {
		return jdbc.sql("SELECT * FROM communities WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query(this::mapCommunity)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Community"));
	}

	private UUID forumCommunity(UUID forumId) {
		return jdbc.sql("SELECT community_id FROM forums WHERE id = :id AND deleted_at IS NULL")
			.param("id", forumId)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Forum"));
	}

	private Topic topic(UUID id) {
		return jdbc.sql("SELECT * FROM topics WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query(this::mapTopic)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Topic"));
	}

	private Post post(UUID id) {
		return jdbc.sql("SELECT * FROM posts WHERE id = :id")
			.param("id", id)
			.query(this::mapPost)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Post"));
	}

	private Community mapCommunity(ResultSet rs, int n) throws SQLException {
		return new Community(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
				rs.getString("description"), rs.getObject("hobby_id", UUID.class), rs.getString("visibility"),
				rs.getObject("owner_id", UUID.class), rs.getInt("member_count"), rs.getTimestamp("created_at").toInstant(),
				rs.getInt("version"), rs.getObject("avatar_file_id", UUID.class), rs.getObject("banner_file_id", UUID.class),
				rs.getString("section"));
	}

	private Topic mapTopic(ResultSet rs, int n) throws SQLException {
		return new Topic(rs.getObject("id", UUID.class), rs.getObject("forum_id", UUID.class),
				rs.getObject("community_id", UUID.class), rs.getObject("author_id", UUID.class), rs.getString("title"),
				rs.getBoolean("pinned"), rs.getBoolean("locked"), rs.getInt("post_count"),
				rs.getTimestamp("last_post_at").toInstant(), rs.getTimestamp("created_at").toInstant(), rs.getInt("score"),
				rs.getObject("solution_post_id", UUID.class));
	}

	private Post mapPost(ResultSet rs, int n) throws SQLException {
		Timestamp edited = rs.getTimestamp("edited_at");
		Timestamp deleted = rs.getTimestamp("deleted_at");
		return new Post(rs.getObject("id", UUID.class), rs.getObject("topic_id", UUID.class),
				rs.getObject("author_id", UUID.class), rs.getString("body"), rs.getObject("reply_to_id", UUID.class),
				edited == null ? null : edited.toInstant(), rs.getTimestamp("created_at").toInstant(),
				deleted == null ? null : deleted.toInstant(), rs.getInt("score"));
	}

	static CommunityUserRef userRef(PublicUser u) {
		return u == null ? null : new CommunityUserRef(u.username(), u.displayName(),
				u.avatarFileId() == null ? null : FileCatalog.thumbUrl(u.avatarFileId()), u.avatarFrame());
	}

	private static CommunityMembershipView membership(Member m) {
		return m == null ? null : new CommunityMembershipView(m.role(), m.status());
	}

	private String uniqueSlug(String source) {
		String base = Normalizer.normalize(source, Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-")
			.replaceAll("(^-+|-+$)", "");
		if (base.length() > 50) {
			base = base.substring(0, 50).replaceAll("-+$", "");
		}
		if (base.isEmpty()) {
			base = "comunidad";
		}
		String candidate = base;
		for (int i = 2; jdbc.sql("SELECT count(*) > 0 FROM communities WHERE slug = :s AND deleted_at IS NULL")
			.param("s", candidate)
			.query(Boolean.class)
			.single(); i++) {
			candidate = base + "-" + i;
		}
		return candidate;
	}

	private static String visibility(String value) {
		String v = value == null ? "PUBLIC" : value;
		if (!List.of("PUBLIC", "PRIVATE").contains(v)) {
			throw ApiException.badRequest("validation", "visibility: PUBLIC or PRIVATE");
		}
		return v;
	}

	private static String required(String value, String field, int max) {
		String v = value == null ? "" : value.strip();
		if (v.isEmpty() || v.length() > max) {
			throw ApiException.badRequest("validation", field + ": 1-" + max + " characters");
		}
		return v;
	}

	private static String optional(String value, String field, int max) {
		String v = value == null ? null : value.strip();
		if (v == null || v.isEmpty()) {
			return null;
		}
		if (v.length() > max) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", field + ": maximum " + max + " characters");
		}
		return v;
	}

}
