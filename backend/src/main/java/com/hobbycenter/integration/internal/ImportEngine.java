package com.hobbycenter.integration.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemImporter;
import com.hobbycenter.content.ItemImporter.ImportResult;
import com.hobbycenter.content.ItemImporter.ImportedItem;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.files.ImageStore;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;

import tools.jackson.databind.json.JsonMapper;

/**
 * Motor de importación común a los conectores (ADR-043): crea o actualiza el item con
 * {@link ItemImporter}, descarga las imágenes nuevas, mantiene la referencia externa
 * y omite los registros cuya huella (checksum) no cambió.
 */
@Component
class ImportEngine {

	private static final Logger log = LoggerFactory.getLogger(ImportEngine.class);

	private static final int MAX_ERRORS = 10;

	private final ItemImporter importer;

	private final ImageStore images;

	private final HobbyCatalog catalog;

	private final ExternalReferenceRepository refs;

	private final TransactionTemplate tx;

	private final JsonMapper json;

	private final IntegrationProperties props;

	private final Clock clock;

	ImportEngine(ItemImporter importer, ImageStore images, HobbyCatalog catalog, ExternalReferenceRepository refs,
			TransactionTemplate tx, JsonMapper json, IntegrationProperties props, Clock clock) {
		this.importer = importer;
		this.images = images;
		this.catalog = catalog;
		this.refs = refs;
		this.tx = tx;
		this.json = json;
		this.props = props;
		this.clock = clock;
	}

	/** Contadores de un job; se guardan en {@code integration_jobs.stats}. */
	static final class Stats {

		int created;

		int updated;

		int unchanged;

		int skipped;

		int failed;

		int imageErrors;

		int droppedAttributes;

		final List<String> errors = new ArrayList<>();

		void error(String message) {
			failed++;
			if (errors.size() < MAX_ERRORS) {
				errors.add(message);
			}
		}

		Map<String, Object> toMap() {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("created", created);
			map.put("updated", updated);
			map.put("unchanged", unchanged);
			map.put("skipped", skipped);
			map.put("failed", failed);
			map.put("imageErrors", imageErrors);
			map.put("droppedAttributes", droppedAttributes);
			map.put("errors", List.copyOf(errors));
			return map;
		}

	}

	/**
	 * Importa los registros (primero los juegos base, después DLC para poder
	 * relacionarlos) y devuelve externalId → itemId de los que quedaron importados.
	 *
	 * @param force reimportar aunque la huella no haya cambiado
	 * @param recreateDeleted crear de nuevo los items importados que se borraron
	 */
	Map<String, UUID> importRecords(Integration integration, CatalogConnector connector, List<ExternalRecord> records,
			boolean force, boolean recreateDeleted, UUID actorId, Stats stats) {
		List<ExternalRecord> ordered = new ArrayList<>(records);
		ordered.sort((a, b) -> Boolean.compare(a.parentExternalId() != null, b.parentExternalId() != null));
		Map<String, UUID> imported = new LinkedHashMap<>();
		for (ExternalRecord record : ordered) {
			try {
				importOne(integration, connector, record, force, recreateDeleted, actorId, stats)
					.ifPresent(id -> imported.put(record.externalId(), id));
			}
			catch (RuntimeException ex) {
				log.warn("Import of {} {} failed", integration.getCode(), record.externalId(), ex);
				stats.error(record.externalId() + ": " + ex.getMessage());
			}
		}
		return imported;
	}

	private Optional<UUID> importOne(Integration integration, CatalogConnector connector, ExternalRecord record,
			boolean force, boolean recreateDeleted, UUID actorId, Stats stats) {
		Optional<ExternalReference> existingRef = refs.findByIntegrationIdAndExternalId(integration.getId(),
				record.externalId());
		boolean itemAlive = existingRef.map(r -> importer.exists(r.getItemId())).orElse(false);
		if (existingRef.isPresent() && !itemAlive && !recreateDeleted) {
			stats.skipped++;
			return Optional.empty();
		}
		String checksum = checksum(record);
		// Sin cambios en el proveedor: se salta, salvo que falte la portada (p. ej. una descarga que falló)
		boolean missingCover = record.coverUrl() != null && existingRef.isPresent()
				&& !existingRef.get().getMedia().containsKey(record.coverUrl());
		if (itemAlive && !force && !missingCover && checksum.equals(existingRef.get().getChecksum())) {
			stats.unchanged++;
			return Optional.of(existingRef.get().getItemId());
		}
		UUID typeId = contentType(integration, record.typeCode());
		Map<String, String> media = new HashMap<>(existingRef.map(ExternalReference::getMedia).orElse(Map.of()));
		Map<String, String> usedMedia = new HashMap<>();
		UUID cover = image(connector, record.coverUrl(), media, usedMedia, actorId, stats);
		List<UUID> screenshots = new ArrayList<>();
		for (String url : record.screenshotUrls().stream().limit(props.maxScreenshots()).toList()) {
			UUID id = image(connector, url, media, usedMedia, actorId, stats);
			if (id != null) {
				screenshots.add(id);
			}
		}
		UUID existingItem = itemAlive ? existingRef.get().getItemId() : null;
		ImportResult result = tx.execute(status -> {
			ImportResult r = importer.upsert(new ImportedItem(existingItem, typeId, record.title(), record.description(),
					record.attributes(), record.releaseDate(), cover, screenshots, actorId, record.titleI18n(),
					record.descriptionI18n(), record.codes(), record.editions()));
			ExternalReference ref = existingRef
				.orElseGet(() -> new ExternalReference(integration.getId(), record.externalId(), r.itemId()));
			ref.relink(r.itemId());
			ref.synced(record.url(), record.updatedAt(), checksum, usedMedia, clock.instant());
			refs.save(ref);
			if (record.parentExternalId() != null) {
				refs.findByIntegrationIdAndExternalId(integration.getId(), record.parentExternalId())
					.ifPresent(parent -> importer.relate(r.itemId(), parent.getItemId(), "EXPANSION_OF"));
			}
			relateAll(integration, r.itemId(), record.related());
			return r;
		});
		if (result.created()) {
			stats.created++;
		}
		else {
			stats.updated++;
		}
		stats.droppedAttributes += result.droppedAttributes().size();
		return Optional.of(result.itemId());
	}

	/** Enlaza con las obras relacionadas que ya están en el catálogo (las demás, cuando lleguen). */
	private void relateAll(Integration integration, UUID itemId, Map<String, String> related) {
		if (related == null) {
			return;
		}
		related.forEach((externalId, type) -> refs.findByIntegrationIdAndExternalId(integration.getId(), externalId)
			.filter(other -> !other.getItemId().equals(itemId) && importer.exists(other.getItemId()))
			.ifPresent(other -> {
				if (type.startsWith("<")) {
					importer.relate(other.getItemId(), itemId, type.substring(1));
				}
				else {
					importer.relate(itemId, other.getItemId(), type);
				}
			}));
	}

	/** Tipo destino: el de la integración o, si el registro indica otro código, ese tipo del mismo hobby. */
	private UUID contentType(Integration integration, String typeCode) {
		if (typeCode == null) {
			return integration.getTargetContentTypeId();
		}
		return catalog.contentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(integration.getHobbyId()) && t.code().equals(typeCode))
			.findFirst()
			.map(ContentTypeSummary::id)
			.orElse(integration.getTargetContentTypeId());
	}

	/** Reutiliza la imagen ya descargada para esa URL o la descarga y guarda. */
	private UUID image(CatalogConnector connector, String url, Map<String, String> media, Map<String, String> used,
			UUID actorId, Stats stats) {
		if (url == null) {
			return null;
		}
		String known = media.get(url);
		if (known != null) {
			used.put(url, known);
			return UUID.fromString(known);
		}
		try {
			byte[] content = CatalogImages.compact(connector.download(url));
			// Imágenes del catálogo: del sistema (sin cuota ni límite por hora del usuario que importa, ADR-056)
			UUID id = images.storeImage(null, FilePurpose.ITEM_IMAGE, url.substring(url.lastIndexOf('/') + 1),
					content);
			used.put(url, id.toString());
			return id;
		}
		catch (RuntimeException ex) {
			log.info("Image {} could not be imported: {}", url, ex.getMessage());
			stats.imageErrors++;
			return null;
		}
	}

	/** Huella de los datos importados (sin la fecha de actualización del proveedor). */
	String checksum(ExternalRecord r) {
		Map<String, Object> canonical = new TreeMap<>();
		canonical.put("title", r.title());
		canonical.put("titleI18n", r.titleI18n() == null ? Map.of() : new TreeMap<>(r.titleI18n()));
		canonical.put("description", r.description());
		canonical.put("descriptionI18n", r.descriptionI18n() == null ? Map.of() : new TreeMap<>(r.descriptionI18n()));
		canonical.put("releaseDate", r.releaseDate() == null ? null : r.releaseDate().toString());
		canonical.put("attributes", new TreeMap<>(r.attributes()));
		canonical.put("cover", r.coverUrl());
		canonical.put("screenshots", r.screenshotUrls().stream().limit(props.maxScreenshots()).toList());
		canonical.put("type", r.typeCode());
		canonical.put("parent", r.parentExternalId());
		// Solo si las trae: así no cambia la huella de las fuentes que no dan relaciones
		if (r.related() != null && !r.related().isEmpty()) {
			canonical.put("related", new TreeMap<>(r.related()));
		}
		if (!r.codes().isEmpty()) {
			canonical.put("codes", r.codes().stream().sorted().toList());
		}
		if (!r.editions().isEmpty()) {
			canonical.put("editions", r.editions().stream().map(Object::toString).sorted().toList());
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
				.digest(json.writeValueAsString(canonical).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Guarda el puesto de popularidad de los items importados, en el orden que da el proveedor (ADR-121). */
	void rankByPopularity(Integration integration, List<String> externalIds) {
		if (externalIds.isEmpty()) {
			return;
		}
		// Por partes: PostgreSQL admite 65 535 parámetros por consulta
		Map<String, UUID> known = new HashMap<>();
		for (int i = 0; i < externalIds.size(); i += 5000) {
			refs.findByIntegrationIdAndExternalIdIn(integration.getId(),
					new java.util.HashSet<>(externalIds.subList(i, Math.min(externalIds.size(), i + 5000))))
				.forEach(r -> known.put(r.getExternalId(), r.getItemId()));
		}
		importer.rankByPopularity(externalIds.stream().map(known::get).filter(java.util.Objects::nonNull).toList());
	}

	/** Item importado por id externo (solo los que siguen vivos). */
	Map<String, UUID> importedItems(Integration integration, Set<String> externalIds) {
		return refs.findByIntegrationIdAndExternalIdIn(integration.getId(), externalIds)
			.stream()
			.filter(r -> importer.exists(r.getItemId()))
			.collect(Collectors.toMap(ExternalReference::getExternalId, ExternalReference::getItemId, (a, b) -> a));
	}

}
