package com.hobbycenter.shops.internal;

import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/** Alta y edición de tiendas y de su equipo (ADR-076). */
@Service
@Transactional
class ShopService {

	/** Tiendas que puede llevar una misma persona como propietaria. */
	static final int MAX_OWNED = 5;

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final FileCatalog files;

	private final EntitlementService entitlements;

	private final com.hobbycenter.shared.security.MfaGuard mfaGuard;

	ShopService(JdbcClient jdbc, UserDirectory users, FileCatalog files, EntitlementService entitlements,
			com.hobbycenter.shared.security.MfaGuard mfaGuard) {
		this.mfaGuard = mfaGuard;
		this.jdbc = jdbc;
		this.users = users;
		this.files = files;
		this.entitlements = entitlements;
	}

	// --- Plan de la tienda (ADR-077): lo da la suscripción de sus propietarios ---------------

	private List<UUID> ownerIds(UUID shopId) {
		return jdbc.sql("SELECT user_id FROM shop_members WHERE shop_id = :s AND role = 'OWNER'")
			.param("s", shopId)
			.query(UUID.class)
			.list();
	}

	/** ¿Algún propietario tiene la ventaja? */
	@Transactional(readOnly = true)
	boolean shopHas(UUID shopId, String feature) {
		return ownerIds(shopId).stream().anyMatch((u) -> entitlements.has(u, feature));
	}

	/** El límite más alto de sus propietarios (null = sin límite). */
	@Transactional(readOnly = true)
	Long shopLimit(UUID shopId, String feature) {
		Long best = 0L;
		for (UUID owner : ownerIds(shopId)) {
			Long l = entitlements.limit(owner, feature);
			if (l == null) {
				return null;
			}
			best = Math.max(best, l);
		}
		return best;
	}

	record Shop(UUID id, String slug, String name, String description, UUID logoFileId, String city, String address,
			String country, String website, String phone, String email, String openingHours, boolean verified,
			String status, Instant createdAt, Double latitude, Double longitude, Double ratingAvg, int ratingCount) {
	}

	record Membership(UUID shopId, String slug, String name, UUID logoFileId, boolean verified, ShopRole role) {
	}

	record Member(UUID userId, ShopRole role, Instant since) {
	}

	record ShopData(String name, String description, UUID logoFileId, String city, String address, String country,
			String website, String phone, String email, String openingHours, Double latitude, Double longitude) {
	}

	private static final String COLUMNS = """
			id, slug, name, description, logo_file_id, city, address, country, website, phone, email, opening_hours,
			verified, status, created_at, latitude, longitude,
			(SELECT round(avg(r.rating)::numeric, 1)::float8 FROM shop_reviews r WHERE r.shop_id = shops.id) AS rating_avg,
			(SELECT count(*) FROM shop_reviews r WHERE r.shop_id = shops.id)::int AS rating_count""";

	/** Moderación: insignia de verificada y suspensión. */
	void setVerified(UUID shopId, boolean verified) {
		int n = jdbc.sql("UPDATE shops SET verified = :v, verified_at = CASE WHEN :v THEN now() END, updated_at = now() WHERE id = :id")
			.param("v", verified)
			.param("id", shopId)
			.update();
		if (n == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found");
		}
	}

	void setStatus(UUID shopId, String status) {
		int n = jdbc.sql("UPDATE shops SET status = :s, updated_at = now() WHERE id = :id")
			.param("s", status)
			.param("id", shopId)
			.update();
		if (n == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found");
		}
	}

	record AdminShop(UUID id, String slug, String name, String city, UUID logoFileId, boolean verified, String status,
			Instant createdAt, long members, long products) {
	}

	@Transactional(readOnly = true)
	List<AdminShop> adminList(Boolean verified, String q) {
		StringBuilder sql = new StringBuilder("SELECT s.id, s.slug, s.name, s.city, s.logo_file_id, s.verified, s.status, "
				+ "s.created_at, (SELECT count(*) FROM shop_members m WHERE m.shop_id = s.id) AS members, "
				+ "(SELECT count(*) FROM shop_products p WHERE p.shop_id = s.id) AS products FROM shops s WHERE true");
		Map<String, Object> params = new java.util.HashMap<>();
		if (verified != null) {
			sql.append(" AND s.verified = :verified");
			params.put("verified", verified);
		}
		if (q != null && !q.isBlank()) {
			sql.append(" AND (lower(s.name) LIKE :q OR lower(s.slug) LIKE :q OR lower(coalesce(s.city, '')) LIKE :q)");
			params.put("q", "%" + q.strip().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%");
		}
		sql.append(" ORDER BY s.verified, s.created_at DESC LIMIT 200");
		return jdbc.sql(sql.toString()).params(params).query(AdminShop.class).list();
	}

	@Transactional(readOnly = true)
	List<Membership> mine(UUID userId) {
		return jdbc.sql("""
				SELECT s.id AS shop_id, s.slug, s.name, s.logo_file_id, s.verified, m.role
				FROM shop_members m JOIN shops s ON s.id = m.shop_id
				WHERE m.user_id = :u ORDER BY m.created_at
				""").param("u", userId).query(Membership.class).list();
	}

	Shop create(UUID userId, ShopData data, String requestedSlug) {
		long owned = jdbc.sql("SELECT count(*) FROM shop_members WHERE user_id = :u AND role = 'OWNER'")
			.param("u", userId)
			.query(Long.class)
			.single();
		if (owned >= MAX_OWNED) {
			throw new ApiException(HttpStatus.CONFLICT, "shop-limit", "You already own the maximum number of shops");
		}
		validate(userId, data);
		String base = slugify(requestedSlug == null || requestedSlug.isBlank() ? data.name() : requestedSlug);
		String slug = base;
		for (int i = 2; exists(slug); i++) {
			slug = base + "-" + i;
		}
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO shops (id, slug, name, description, logo_file_id, city, address, country, website, phone, email,
				                   opening_hours, latitude, longitude, created_by)
				VALUES (:id, :slug, :name, :description, :logo, :city, :address, :country, :website, :phone, :email,
				        :hours, :lat, :lng, :user)
				""").params(params(data)).param("id", id).param("slug", slug).param("user", userId).update();
		jdbc.sql("INSERT INTO shop_members (shop_id, user_id, role) VALUES (:s, :u, 'OWNER')")
			.param("s", id)
			.param("u", userId)
			.update();
		return find(id).orElseThrow();
	}

	Shop update(UUID shopId, UUID userId, ShopData data) {
		requireRole(shopId, userId, true);
		validate(userId, data);
		jdbc.sql("""
				UPDATE shops SET name = :name, description = :description, logo_file_id = :logo, city = :city,
				  address = :address, country = :country, website = :website, phone = :phone, email = :email,
				  opening_hours = :hours, latitude = :lat, longitude = :lng, updated_at = now()
				WHERE id = :id
				""").params(params(data)).param("id", shopId).update();
		return find(shopId).orElseThrow();
	}

	@Transactional(readOnly = true)
	Optional<Shop> bySlug(String slug) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shops WHERE slug = :slug")
			.param("slug", slug)
			.query(Shop.class)
			.optional();
	}

	@Transactional(readOnly = true)
	Optional<Shop> find(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shops WHERE id = :id").param("id", id).query(Shop.class).optional();
	}

	@Transactional(readOnly = true)
	Optional<ShopRole> role(UUID shopId, UUID userId) {
		if (userId == null) {
			return Optional.empty();
		}
		return jdbc.sql("SELECT role FROM shop_members WHERE shop_id = :s AND user_id = :u")
			.param("s", shopId)
			.param("u", userId)
			.query((rs, n) -> ShopRole.valueOf(rs.getString(1)))
			.optional();
	}

	/** Papel de la persona; 404 si no es miembro (no se revela la tienda) y 403 si no le alcanza. */
	ShopRole requireRole(UUID shopId, UUID userId, boolean edit) {
		ShopRole role = role(shopId, userId)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found"));
		// Los equipos de tienda gestionan con la verificación en dos pasos (ADR-093)
		mfaGuard.require();
		if (edit && !role.canEdit()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-forbidden", "Your role cannot do this");
		}
		return role;
	}

	@Transactional(readOnly = true)
	List<Member> members(UUID shopId, UUID userId) {
		requireRole(shopId, userId, false);
		return jdbc.sql("SELECT user_id, role, created_at AS since FROM shop_members WHERE shop_id = :s ORDER BY role, created_at")
			.param("s", shopId)
			.query(Member.class)
			.list();
	}

	/** El propietario añade a alguien (o le cambia el papel) por su usuario. */
	void setMember(UUID shopId, UUID ownerId, String username, ShopRole role) {
		requireOwner(shopId, ownerId);
		UUID target = users.byUsername(username.strip().replaceFirst("^@", ""))
			.map(UserDirectory.PublicUser::id)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "user-not-found", "User not found"));
		if (role != ShopRole.OWNER && target.equals(ownerId) && owners(shopId) <= 1) {
			throw new ApiException(HttpStatus.CONFLICT, "last-owner", "A shop needs at least one owner");
		}
		jdbc.sql("""
				INSERT INTO shop_members (shop_id, user_id, role) VALUES (:s, :u, :r)
				ON CONFLICT (shop_id, user_id) DO UPDATE SET role = EXCLUDED.role
				""").param("s", shopId).param("u", target).param("r", role.name()).update();
	}

	/** Quita a un miembro: el propietario a cualquiera y cada uno a sí mismo (salir). */
	void removeMember(UUID shopId, UUID actorId, String username) {
		ShopRole actorRole = requireRole(shopId, actorId, false);
		UUID target = users.byUsername(username.strip().replaceFirst("^@", ""))
			.map(UserDirectory.PublicUser::id)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "user-not-found", "User not found"));
		if (!target.equals(actorId) && actorRole != ShopRole.OWNER) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-forbidden", "Only owners manage the team");
		}
		Optional<ShopRole> targetRole = role(shopId, target);
		if (targetRole.isEmpty()) {
			return;
		}
		if (targetRole.get() == ShopRole.OWNER && owners(shopId) <= 1) {
			throw new ApiException(HttpStatus.CONFLICT, "last-owner", "A shop needs at least one owner");
		}
		jdbc.sql("DELETE FROM shop_members WHERE shop_id = :s AND user_id = :u")
			.param("s", shopId)
			.param("u", target)
			.update();
	}

	private void requireOwner(UUID shopId, UUID userId) {
		if (requireRole(shopId, userId, false) != ShopRole.OWNER) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-forbidden", "Only owners manage the team");
		}
	}

	private long owners(UUID shopId) {
		return jdbc.sql("SELECT count(*) FROM shop_members WHERE shop_id = :s AND role = 'OWNER'")
			.param("s", shopId)
			.query(Long.class)
			.single();
	}

	private boolean exists(String slug) {
		return jdbc.sql("SELECT count(*) FROM shops WHERE slug = :s").param("s", slug).query(Long.class).single() > 0;
	}

	/** El logo tiene que ser una imagen pública subida por quien edita. */
	private void validate(UUID userId, ShopData data) {
		if (data.logoFileId() != null) {
			FileCatalog.StoredFile f = files.find(data.logoFileId())
				.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-logo", "Logo not found"));
			if (!userId.equals(f.ownerId()) || !f.publicFile() || !f.contentType().startsWith("image/")) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-logo", "Logo must be your public image");
			}
		}
		if (data.website() != null && !data.website().isBlank() && !data.website().matches("(?i)^https?://\\S+$")) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-website", "Website must be an http(s) URL");
		}
	}

	private static Map<String, Object> params(ShopData d) {
		Map<String, Object> m = new java.util.HashMap<>();
		m.put("name", d.name().strip());
		m.put("description", blank(d.description()));
		m.put("logo", d.logoFileId());
		m.put("city", blank(d.city()));
		m.put("address", blank(d.address()));
		m.put("country", d.country() == null || d.country().isBlank() ? null : d.country().toUpperCase(Locale.ROOT));
		m.put("website", blank(d.website()));
		m.put("phone", blank(d.phone()));
		m.put("email", blank(d.email()));
		m.put("hours", blank(d.openingHours()));
		// Ubicación aproximada de la tienda (~100 m), para «cerca de mí»
		m.put("lat", d.latitude() == null ? null : Math.round(d.latitude() * 1000) / 1000.0);
		m.put("lng", d.longitude() == null ? null : Math.round(d.longitude() * 1000) / 1000.0);
		return m;
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	static String slugify(String text) {
		String s = Normalizer.normalize(text, Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-")
			.replaceAll("^-+|-+$", "");
		if (s.length() > 50) {
			s = s.substring(0, 50).replaceAll("-+$", "");
		}
		return s.length() < 3 ? "tienda-" + s + (s.isEmpty() ? "" : "-") + Long.toString(System.nanoTime() % 100000, 36)
				: s;
	}

}
