package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.files.FileReferences;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Ficha de una copia concreta de lo que se tiene (ADR-248): si está graduada, por quién, su nota y su
 * certificado; lo que vale, dónde está y sus fotos. Es opcional: las demás copias siguen siendo solo una
 * cantidad. Solo la ve su dueño.
 */
@Service
@Transactional
class CopyService implements FileReferences {

	static final int MAX_PHOTOS = 6;

	/** Cuánto se guarda la ficha de algo que ya no se tiene, por si se deshace o vuelve. */
	private static final Duration KEEP = Duration.ofDays(30);

	/** Cartas, cómics y videojuegos; OTHER, cualquier otra. */
	static final List<String> COMPANIES = List.of("PSA", "BGS", "CGC", "SGC", "TAG", "ACE", "PCA", "GRAAD", "AFG", "CBCS",
			"WATA", "VGA", "OTHER");

	private final JdbcClient jdbc;

	private final FileCatalog files;

	private final ObjectMapper json;

	private final Clock clock;

	CopyService(JdbcClient jdbc, FileCatalog files, ObjectMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.files = files;
		this.json = json;
		this.clock = clock;
	}

	/** @param company empresa que la graduó; null = sin graduar (entonces no lleva nota ni certificado) */
	record CopyRequest(String company, BigDecimal grade, String certificate, Long valueCents, String currency,
			String location, String notes, List<UUID> photoFileIds) {
	}

	record CopyPhotoView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String url,
			@Schema(requiredMode = REQUIRED) String thumbUrl) {
	}

	record CopyView(@Schema(requiredMode = REQUIRED) UUID id, String company, BigDecimal grade, String certificate,
			Long valueCents, String currency, String location, String notes,
			@Schema(requiredMode = REQUIRED) List<CopyPhotoView> photos) {
	}

	@Transactional(readOnly = true)
	List<CopyView> list(UUID userId, UUID itemId) {
		return jdbc.sql("SELECT * FROM item_copies WHERE user_id = :u AND item_id = :i ORDER BY created_at, id")
			.param("u", userId)
			.param("i", itemId)
			.query(this::view)
			.list();
	}

	CopyView create(UUID userId, UUID itemId, CopyRequest r) {
		CopyRequest c = valid(userId, r);
		// Con la fila bloqueada, dos envíos a la vez no pasan del número de copias
		int quantity = jdbc.sql("""
				SELECT quantity FROM user_items
				WHERE user_id = :u AND item_id = :i AND in_collection AND deleted_at IS NULL FOR UPDATE
				""")
			.param("u", userId)
			.param("i", itemId)
			.query(Integer.class)
			.optional()
			.orElseThrow(() -> ApiException.unprocessable("not-in-collection", "Only items in the collection have copies"));
		if (list(userId, itemId).size() >= quantity) {
			throw ApiException.unprocessable("all-copies-detailed", "Every copy already has its record");
		}
		UUID id = UUID.randomUUID();
		params(jdbc.sql("""
				INSERT INTO item_copies (id, user_id, item_id, company, grade, certificate, value_cents, currency, location,
				                         notes, photo_file_ids, created_at)
				VALUES (:id, :u, :i, :company, :grade, :certificate, :value, :currency, :location, :notes,
				        CAST(:photos AS jsonb), :now)
				"""), c).param("id", id)
			.param("u", userId)
			.param("i", itemId)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return own(userId, id);
	}

	CopyView update(UUID userId, UUID id, CopyRequest r) {
		own(userId, id);
		params(jdbc.sql("""
				UPDATE item_copies SET company = :company, grade = :grade, certificate = :certificate, value_cents = :value,
				       currency = :currency, location = :location, notes = :notes, photo_file_ids = CAST(:photos AS jsonb)
				WHERE id = :id AND user_id = :u
				"""), valid(userId, r)).param("id", id).param("u", userId).update();
		return own(userId, id);
	}

	void delete(UUID userId, UUID id) {
		if (jdbc.sql("DELETE FROM item_copies WHERE id = :id AND user_id = :u").param("id", id).param("u", userId).update() == 0) {
			throw ApiException.notFound("Copy");
		}
	}

	/** Las fichas de lo que hace un mes que no se tiene; sus fotos las borra luego la limpieza de ficheros. */
	int forgetGone() {
		return jdbc.sql("""
				DELETE FROM item_copies c WHERE created_at < :since AND NOT EXISTS (
				  SELECT 1 FROM user_items u WHERE u.user_id = c.user_id AND u.item_id = c.item_id
				    AND ((u.in_collection AND u.deleted_at IS NULL) OR greatest(u.updated_at, u.deleted_at) > :since))
				""").param("since", Timestamp.from(clock.instant().minus(KEEP))).update();
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT CAST(p AS uuid) FROM item_copies, jsonb_array_elements_text(photo_file_ids) p
				WHERE CAST(p AS uuid) IN (:ids)
				""").param("ids", fileIds).query(UUID.class).list());
	}

	private CopyRequest valid(UUID userId, CopyRequest r) {
		String company = blank(r.company()) ? null : r.company().strip().toUpperCase(Locale.ROOT);
		check(company == null || COMPANIES.contains(company), "company: one of " + COMPANIES);
		BigDecimal grade = company == null ? null : r.grade();
		check(grade == null || grade.signum() >= 0 && grade.compareTo(BigDecimal.TEN) <= 0
				&& grade.stripTrailingZeros().scale() <= 1, "grade: 0-10, up to one decimal");
		String currency = r.valueCents() == null ? null : blank(r.currency()) ? "EUR" : r.currency().strip().toUpperCase(Locale.ROOT);
		check(r.valueCents() == null || r.valueCents() >= 0 && r.valueCents() <= 100_000_000_00L, "valueCents: out of range");
		check(currency == null || currency.matches("[A-Z]{3}"), "currency: ISO 4217 code");
		List<UUID> photos = r.photoFileIds() == null ? List.of() : r.photoFileIds().stream().distinct().toList();
		check(photos.size() <= MAX_PHOTOS, "photoFileIds: up to " + MAX_PHOTOS);
		for (UUID photo : photos) {
			files.find(photo)
				.filter(f -> f.purpose() == FilePurpose.COPY_PHOTO && userId.equals(f.ownerId()))
				.orElseThrow(() -> ApiException.unprocessable("invalid-photo", "Unknown photo"));
		}
		return new CopyRequest(company, grade, company == null ? null : text(r.certificate(), 40, "certificate"),
				r.valueCents(), currency, CollectionService.place(r.location()), text(r.notes(), 1000, "notes"), photos);
	}

	private static String text(String value, int max, String field) {
		if (blank(value)) {
			return null;
		}
		check(value.strip().length() <= max, field + ": up to " + max + " characters");
		return value.strip();
	}

	private static boolean blank(String s) {
		return s == null || s.isBlank();
	}

	private static void check(boolean ok, String message) {
		if (!ok) {
			throw ApiException.badRequest("validation", message);
		}
	}

	private JdbcClient.StatementSpec params(JdbcClient.StatementSpec q, CopyRequest c) {
		return q.param("company", c.company(), Types.VARCHAR)
			.param("grade", c.grade(), Types.NUMERIC)
			.param("certificate", c.certificate(), Types.VARCHAR)
			.param("value", c.valueCents(), Types.BIGINT)
			.param("currency", c.currency(), Types.VARCHAR)
			.param("location", c.location(), Types.VARCHAR)
			.param("notes", c.notes(), Types.VARCHAR)
			.param("photos", json.writeValueAsString(c.photoFileIds()));
	}

	private CopyView own(UUID userId, UUID id) {
		return jdbc.sql("SELECT * FROM item_copies WHERE id = :id AND user_id = :u")
			.param("id", id)
			.param("u", userId)
			.query(this::view)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Copy"));
	}

	private CopyView view(ResultSet rs, int n) throws SQLException {
		List<UUID> photos = json.readValue(rs.getString("photo_file_ids"), new TypeReference<List<UUID>>() {
		});
		BigDecimal grade = rs.getBigDecimal("grade");
		return new CopyView(rs.getObject("id", UUID.class), rs.getString("company"), grade, rs.getString("certificate"),
				rs.getObject("value_cents", Long.class), rs.getString("currency"), rs.getString("location"),
				rs.getString("notes"), photos.stream()
					.map(p -> new CopyPhotoView(p, FileCatalog.url(p), FileCatalog.thumbUrl(p)))
					.toList());
	}

}
