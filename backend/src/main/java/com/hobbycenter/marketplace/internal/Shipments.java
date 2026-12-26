package com.hobbycenter.marketplace.internal;

import java.sql.Types;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ShipmentPhotoView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ShipmentRequest;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Con qué manda cada parte lo suyo (ADR-331): empresa, número de seguimiento y fotos del paquete. Todo es
 * opcional. Lo ven las dos partes y, si hay disputa, quien la revisa.
 */
@Component
class Shipments {

	static final int MAX_PHOTOS = 4;

	private static final Pattern TRACKING = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 ./-]{3,59}");

	/** @param tracking null si no lo hay */
	record Shipment(UUID transactionId, UUID userId, String carrier, String tracking, List<ShipmentPhotoView> photos) {
	}

	private final JdbcClient jdbc;

	private final FileCatalog files;

	private final JsonMapper json;

	Shipments(JdbcClient jdbc, FileCatalog files, JsonMapper json) {
		this.jdbc = jdbc;
		this.files = files;
		this.json = json;
	}

	Map<UUID, List<Shipment>> of(Collection<UUID> transactionIds) {
		Map<UUID, List<Shipment>> out = new HashMap<>();
		if (!transactionIds.isEmpty()) {
			jdbc.sql("""
					SELECT transaction_id, user_id, carrier, tracking, photo_file_ids::text FROM marketplace_shipments
					WHERE transaction_id IN (:ids) ORDER BY updated_at
					""").param("ids", transactionIds).query((rs, n) -> {
				List<UUID> photos = json.readValue(rs.getString(5), new TypeReference<List<UUID>>() {
				});
				Shipment s = new Shipment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
						photos.stream().map(p -> new ShipmentPhotoView(p, FileCatalog.url(p), FileCatalog.thumbUrl(p))).toList());
				return out.computeIfAbsent(s.transactionId(), k -> new java.util.ArrayList<>()).add(s);
			}).list();
		}
		return out;
	}

	/** Guarda lo que se sabe del envío; sin nada, lo quita. Devuelve si el número de seguimiento es nuevo. */
	boolean save(UUID transactionId, UUID userId, ShipmentRequest r) {
		String carrier = clean(r.carrier());
		String tracking = clean(r.tracking());
		if (carrier != null && carrier.length() > 60) {
			throw ApiException.badRequest("validation", "carrier: up to 60 characters");
		}
		if (tracking != null && !TRACKING.matcher(tracking).matches()) {
			throw ApiException.badRequest("validation", "tracking: 4 to 60 letters, digits, spaces, dots, slashes or hyphens");
		}
		List<UUID> photos = r.photoFileIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(r.photoFileIds()));
		if (photos.size() > MAX_PHOTOS) {
			throw ApiException.badRequest("validation", "photoFileIds: up to " + MAX_PHOTOS);
		}
		for (UUID photo : photos) {
			files.find(photo)
				.filter(f -> f.purpose() == FilePurpose.PACKAGE_PHOTO && userId.equals(f.ownerId()))
				.orElseThrow(() -> ApiException.unprocessable("invalid-photo", "Unknown photo"));
		}
		String before = of(List.of(transactionId)).getOrDefault(transactionId, List.of())
			.stream()
			.filter(s -> s.userId().equals(userId))
			.map(Shipment::tracking)
			.filter(java.util.Objects::nonNull)
			.findFirst()
			.orElse(null);
		if (carrier == null && tracking == null && photos.isEmpty()) {
			jdbc.sql("DELETE FROM marketplace_shipments WHERE transaction_id = :t AND user_id = :u")
				.param("t", transactionId)
				.param("u", userId)
				.update();
			return false;
		}
		jdbc.sql("""
				INSERT INTO marketplace_shipments (transaction_id, user_id, carrier, tracking, photo_file_ids)
				VALUES (:t, :u, :carrier, :tracking, CAST(:photos AS jsonb))
				ON CONFLICT (transaction_id, user_id) DO UPDATE SET carrier = :carrier, tracking = :tracking,
				  photo_file_ids = CAST(:photos AS jsonb), updated_at = now()
				""")
			.param("t", transactionId)
			.param("u", userId)
			.param("carrier", carrier, Types.VARCHAR)
			.param("tracking", tracking, Types.VARCHAR)
			.param("photos", json.writeValueAsString(photos))
			.update();
		return tracking != null && !tracking.equals(before);
	}

	private static String clean(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

}
