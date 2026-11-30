package com.hobbycenter.content.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemCatalog.EditionSummary;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Ediciones y variantes de un item (ADR-099). Cualquiera con sesión puede añadir la que tiene (pasa
 * por el antispam); la cambia o la borra quien la creó o quien edita el catálogo.
 */
@Service
@Transactional
public class EditionService {

	static final int MAX_PER_ITEM = 200;

	record EditionData(String label, Integer year, String language, String format, String finish, String code) {
	}

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ContentGuard guard;

	private final Clock clock;

	EditionService(JdbcClient jdbc, ItemRepository items, ContentGuard guard, Clock clock) {
		this.jdbc = jdbc;
		this.items = items;
		this.guard = guard;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<EditionSummary> list(UUID itemId) {
		return jdbc.sql("""
				SELECT id, item_id, label, year, language, format, finish, code FROM item_editions
				WHERE item_id = :i AND deleted_at IS NULL ORDER BY year NULLS LAST, lower(label)
				""").param("i", itemId).query(EditionService::map).list();
	}

	@Transactional(readOnly = true)
	public Map<UUID, EditionSummary> byIds(Collection<UUID> ids) {
		Map<UUID, EditionSummary> out = new HashMap<>();
		if (ids == null || ids.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT id, item_id, label, year, language, format, finish, code FROM item_editions
				WHERE id IN (:ids) AND deleted_at IS NULL
				""").param("ids", ids).query(EditionService::map).list().forEach(e -> out.put(e.id(), e));
		return out;
	}

	EditionSummary create(UUID itemId, UUID userId, EditionData data) {
		Item item = items.findById(itemId)
			.filter(i -> i.getDeletedAt() == null && i.getStatus() == Item.Status.PUBLISHED)
			.orElseThrow(() -> ApiException.notFound("Item"));
		EditionData d = clean(data);
		guard.check(userId, ContentGuard.Kind.EDITION, d.label());
		long count = jdbc.sql("SELECT count(*) FROM item_editions WHERE item_id = :i AND deleted_at IS NULL")
			.param("i", item.getId())
			.query(Long.class)
			.single();
		if (count >= MAX_PER_ITEM) {
			throw ApiException.unprocessable("edition-limit", "Too many editions for this item");
		}
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO item_editions (id, item_id, label, year, language, format, finish, code, created_by, created_at)
					VALUES (:id, :item, :label, :year, :language, :format, :finish, :code, :user, :now)
					""")
				.param("id", id)
				.param("item", item.getId())
				.param("label", d.label())
				.param("year", d.year())
				.param("language", d.language())
				.param("format", d.format())
				.param("finish", d.finish())
				.param("code", d.code())
				.param("user", userId)
				.param("now", Timestamp.from(clock.instant()))
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("edition-exists", "There is already an edition with that name");
		}
		guard.published(userId, ContentGuard.Kind.EDITION, id, d.label());
		return byIds(List.of(id)).get(id);
	}

	EditionSummary update(UUID id, UUID userId, EditionData data) {
		requireEditable(id, userId);
		EditionData d = clean(data);
		guard.check(userId, ContentGuard.Kind.EDITION, d.label());
		try {
			jdbc.sql("""
					UPDATE item_editions SET label = :label, year = :year, language = :language, format = :format,
					       finish = :finish, code = :code WHERE id = :id
					""")
				.param("id", id)
				.param("label", d.label())
				.param("year", d.year())
				.param("language", d.language())
				.param("format", d.format())
				.param("finish", d.finish())
				.param("code", d.code())
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("edition-exists", "There is already an edition with that name");
		}
		return byIds(List.of(id)).get(id);
	}

	void delete(UUID id, UUID userId) {
		requireEditable(id, userId);
		jdbc.sql("UPDATE item_editions SET deleted_at = :now WHERE id = :id")
			.param("id", id)
			.param("now", Timestamp.from(clock.instant()))
			.update();
	}

	private void requireEditable(UUID id, UUID userId) {
		UUID creator = jdbc.sql("SELECT created_by FROM item_editions WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query((rs, n) -> rs.getObject(1, UUID.class))
			.optional()
			.orElseThrow(() -> ApiException.notFound("Edition"));
		boolean staff = CurrentUser.hasAuthority(ItemService.WRITE) || CurrentUser.hasAuthority(ItemService.MODERATE);
		if (!staff && !userId.equals(creator)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "Only its author or the catalog team can change it");
		}
	}

	private static EditionData clean(EditionData d) {
		if (d == null || d.label() == null || d.label().isBlank() || d.label().strip().length() > 120) {
			throw ApiException.badRequest("validation", "label: 1-120 characters");
		}
		if (d.year() != null && (d.year() < 1800 || d.year() > 2200)) {
			throw ApiException.badRequest("validation", "year: 1800-2200");
		}
		String code = d.code() == null ? null : d.code().replaceAll("[\\s-]", "");
		if (code != null && !code.isEmpty() && !code.matches("[0-9A-Za-z]{4,20}")) {
			throw ApiException.badRequest("validation", "code: 4-20 letters or digits");
		}
		return new EditionData(d.label().strip(), d.year(), trim(d.language(), 10), trim(d.format(), 60),
				trim(d.finish(), 60), code == null || code.isEmpty() ? null : code);
	}

	private static String trim(String s, int max) {
		if (s == null || s.isBlank()) {
			return null;
		}
		String t = s.strip();
		if (t.length() > max) {
			throw ApiException.badRequest("validation", "text too long (max " + max + ")");
		}
		return t;
	}

	private static EditionSummary map(ResultSet rs, int n) throws SQLException {
		return new EditionSummary(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
				rs.getString("label"), (Integer) rs.getObject("year"), rs.getString("language"), rs.getString("format"),
				rs.getString("finish"), rs.getString("code"));
	}

}
