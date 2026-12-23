package com.hobbycenter.content.internal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Calcula en segundo plano la huella del dibujo de las portadas de las cartas (ADR-159):
 * las de los tipos con sets ({@code set_grouping}) que no la tienen o cuya portada ha
 * cambiado. Lee la miniatura (480 px), que basta y es ligera. Si una imagen no se puede
 * leer, se guarda sin huella para no repetirla hasta que cambie la portada.
 */
@Component
class CardPictureIndex {

	private static final Logger log = LoggerFactory.getLogger(CardPictureIndex.class);

	/** Portadas por vuelta. */
	static final int BATCH = 100;

	/** Tiempo máximo de una ejecución: lo que falte, en la siguiente. */
	static final Duration BUDGET = Duration.ofMinutes(3);

	private final JdbcClient jdbc;

	private final HobbyCatalog catalog;

	private final FileCatalog files;

	private final Clock clock;

	private final CatalogPulse pulse;

	CardPictureIndex(JdbcClient jdbc, HobbyCatalog catalog, FileCatalog files, Clock clock, CatalogPulse pulse) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.files = files;
		this.clock = clock;
		this.pulse = pulse;
	}

	@Scheduled(initialDelayString = "${hobbycenter.content.card-pictures-initial-delay-ms:180000}",
			fixedDelayString = "${hobbycenter.content.card-pictures-delay-ms:120000}")
	void scheduled() {
		ClusterLock.exclusively("content.card-pictures", BUDGET.plusMinutes(2),
				() -> pulse.ifChanged("content.card-pictures", this::indexPending));
	}

	/** Calcula las huellas que faltan, hasta acabar o agotar {@link #BUDGET}; devuelve cuántas. */
	int indexPending() {
		List<UUID> types = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.setGrouping() != null)
			.map(ContentTypeSummary::id)
			.toList();
		if (types.isEmpty()) {
			return 0;
		}
		Instant until = clock.instant().plus(BUDGET);
		int done = 0;
		while (clock.instant().isBefore(until)) {
			List<Pending> batch = jdbc.sql("""
					SELECT i.id, i.cover_file_id FROM items i LEFT JOIN item_pictures p ON p.item_id = i.id
					WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.cover_file_id IS NOT NULL
					  AND i.content_type_id IN (:types) AND (p.item_id IS NULL OR p.file_id <> i.cover_file_id)
					ORDER BY i.id
					LIMIT :limit
					""")
				.param("types", types)
				.param("limit", BATCH)
				.query((rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
				.list();
			if (batch.isEmpty()) {
				break;
			}
			for (Pending p : batch) {
				CardPicture.Print print = print(p.fileId());
				jdbc.sql("""
						INSERT INTO item_pictures (item_id, file_id, fine, coarse, computed_at)
						VALUES (:item, :file, CAST(:fine AS bytea), CAST(:coarse AS bytea), :now)
						ON CONFLICT (item_id) DO UPDATE SET file_id = EXCLUDED.file_id, fine = EXCLUDED.fine,
						  coarse = EXCLUDED.coarse, computed_at = EXCLUDED.computed_at
						""")
					.param("item", p.itemId())
					.param("file", p.fileId())
					.param("fine", print == null ? null : print.fine())
					.param("coarse", print == null ? null : print.coarse())
					.param("now", java.sql.Timestamp.from(clock.instant()))
					.update();
				done++;
			}
		}
		if (done > 0) {
			log.info("Huellas de cartas calculadas: {}", done);
		}
		return done;
	}

	private CardPicture.Print print(UUID fileId) {
		try {
			byte[] bytes = files.previewBytes(fileId).orElse(null);
			BufferedImage image = bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
			return image == null ? null : CardPicture.of(image);
		}
		catch (Exception e) {
			log.debug("No se pudo leer la portada {}: {}", fileId, e.toString());
			return null;
		}
	}

	private record Pending(UUID itemId, UUID fileId) {
	}

}
