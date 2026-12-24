package com.hobbycenter.files.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;
import com.hobbycenter.files.ObjectStorage;

/**
 * Mantenimiento nocturno de Files: borra los ficheros que nadie usa (más antiguos que
 * {@code orphan-age}, preguntando a cada módulo con {@link FileReferences}) y genera las
 * miniaturas que faltan de las imágenes anteriores a que existieran.
 */
@Component
class FilesMaintenance {

	private static final Logger log = LoggerFactory.getLogger(FilesMaintenance.class);

	private static final int BATCH = 500;

	private static final int THUMBS_PER_RUN = 1000;

	private final JdbcClient jdbc;

	private final ObjectStorage storage;

	private final SmallImages smallImages;

	private final List<FileReferences> references;

	private final FilesProperties props;

	private final Clock clock;

	FilesMaintenance(JdbcClient jdbc, ObjectStorage storage, SmallImages smallImages, List<FileReferences> references,
			FilesProperties props, Clock clock) {
		this.jdbc = jdbc;
		this.storage = storage;
		this.smallImages = smallImages;
		this.references = references;
		this.props = props;
		this.clock = clock;
	}

	@Scheduled(cron = "0 10 4 * * *", zone = "UTC")
	void nightly() {
		try {
			// Una sola instancia a la vez (ADR-054)
			com.hobbycenter.shared.cluster.ClusterLock.exclusively("files.maintenance", java.time.Duration.ofHours(1), () -> {
				int removed = removeOrphans();
				int thumbs = backfillThumbnails();
				log.info("Files maintenance: {} orphan files removed, {} thumbnails generated", removed, thumbs);
			});
		}
		catch (RuntimeException ex) {
			log.warn("Files maintenance failed", ex);
		}
	}

	/** @return ficheros borrados */
	int removeOrphans() {
		Timestamp before = Timestamp.from(clock.instant().minus(props.orphanAge()));
		int removed = 0;
		UUID after = new UUID(0, 0);
		while (true) {
			record Row(UUID id, String bucket, String key, String thumb, String small) {
			}
			List<Row> batch = jdbc.sql("""
					SELECT id, bucket, object_key, thumb_key, small_key FROM files
					WHERE deleted_at IS NULL AND created_at < :before AND id > :after ORDER BY id LIMIT :limit
					""")
				.param("before", before)
				.param("after", after)
				.param("limit", BATCH)
				.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)))
				.list();
			if (batch.isEmpty()) {
				return removed;
			}
			after = batch.getLast().id();
			Set<UUID> ids = new HashSet<>();
			batch.forEach(r -> ids.add(r.id()));
			Set<UUID> used = new HashSet<>();
			for (FileReferences ref : references) {
				used.addAll(ref.inUse(ids));
			}
			for (Row r : batch) {
				if (used.contains(r.id())) {
					continue;
				}
				jdbc.sql("UPDATE files SET deleted_at = now() WHERE id = :id").param("id", r.id()).update();
				try {
					storage.delete(r.bucket(), r.key());
					if (r.thumb() != null) {
						storage.delete(r.bucket(), r.thumb());
					}
					if (r.small() != null && !r.small().equals(r.thumb()) && !r.small().equals(r.key())) {
						storage.delete(r.bucket(), r.small());
					}
				}
				catch (RuntimeException ex) {
					log.warn("Could not delete object {} of orphan file {}", r.key(), r.id(), ex);
				}
				removed++;
			}
		}
	}

	/** Las que no tienen miniatura y las PNG, que pesan mucho más (ADR-285). @return imágenes puestas al día */
	int backfillThumbnails() {
		List<UUID> ids = jdbc.sql("""
				SELECT id FROM files
				WHERE deleted_at IS NULL AND small_key IS NULL
				  AND (content_type IN ('image/png', 'image/gif')
				       OR content_type = 'image/jpeg' AND thumb_key IS NULL AND (width > :size OR height > :size))
				ORDER BY created_at DESC LIMIT :limit
				""")
			.param("size", SmallImages.THUMB_SIZE)
			.param("limit", THUMBS_PER_RUN)
			.query(UUID.class)
			.list();
		int done = 0;
		for (UUID id : ids) {
			try {
				if (smallImages.make(id)) {
					done++;
				}
			}
			catch (RuntimeException ex) {
				log.warn("Could not generate the thumbnail of file {}", id, ex);
			}
		}
		return done;
	}

}
