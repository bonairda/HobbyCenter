package com.hobbycenter.files.internal;

import java.awt.image.BufferedImage;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.ObjectStorage;
import com.hobbycenter.shared.web.ApiException;

import jakarta.annotation.PreDestroy;

/**
 * Copias reducidas de cada imagen: la miniatura y la pequeña (ADR-285). Las de una imagen nueva se hacen al subirla;
 * la pequeña de las anteriores, la primera vez que alguien la ve: hay cientos de miles y la mayoría no se mira nunca.
 * Va por detrás; mientras, se sirve la miniatura.
 */
@Component
class SmallImages {

	private static final Logger log = LoggerFactory.getLogger(SmallImages.class);

	/** Lado mayor de la miniatura: rejillas de tarjetas. */
	static final int THUMB_SIZE = 480;

	/** Lado mayor de la pequeña: filas de una lista y avatares. */
	static final int SMALL_SIZE = 320;

	private final JdbcClient jdbc;

	private final ObjectStorage storage;

	private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

	/** Dos a la vez y una cola corta: lo que no quepa se hará la próxima vez que se vea. */
	private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
			new LinkedBlockingQueue<>(500), Thread.ofPlatform().name("small-images-", 0).daemon().factory());

	SmallImages(JdbcClient jdbc, ObjectStorage storage) {
		this.jdbc = jdbc;
		this.storage = storage;
		executor.allowCoreThreadTimeOut(true);
	}

	void later(UUID id) {
		if (!pending.add(id)) {
			return;
		}
		try {
			executor.execute(() -> {
				try {
					make(id);
				}
				catch (RuntimeException ex) {
					log.warn("Could not make the small image of file {}: {}", id, ex.toString());
				}
				finally {
					pending.remove(id);
				}
			});
		}
		catch (RejectedExecutionException ex) {
			pending.remove(id);
		}
	}

	/** @return si la ha hecho */
	boolean make(UUID id) {
		record Row(String bucket, String key, String thumb, String contentType) {
		}
		Row r = jdbc.sql("""
				SELECT bucket, object_key, thumb_key, content_type FROM files
				WHERE id = :id AND deleted_at IS NULL AND small_key IS NULL AND content_type <> 'image/webp'
				""")
			.param("id", id)
			.query((rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
			.optional()
			.orElse(null);
		if (r == null) {
			return false;
		}
		byte[] original = storage.get(r.bucket(), r.key());
		Derived d;
		try {
			d = derive(r.bucket(), r.key(), FileService.read(original), "image/jpeg".equals(r.contentType()),
					original.length, r.thumb());
		}
		catch (ApiException ex) {
			// No se puede abrir: se queda con lo que hay y no se vuelve a intentar
			d = new Derived(r.thumb(), r.thumb() != null ? r.thumb() : r.key());
		}
		return jdbc.sql("UPDATE files SET small_key = :s, thumb_key = :t WHERE id = :id AND deleted_at IS NULL")
			.param("s", d.small())
			.param("t", d.thumb())
			.param("id", id)
			.update() > 0;
	}

	/** Claves de las copias reducidas; {@code small} es la que se sirve en pequeño, sea o no una copia. */
	record Derived(String thumb, String small) {
	}

	/**
	 * Guarda la miniatura y la pequeña de una imagen.
	 * @param size lo que pesa el original
	 * @param thumb la miniatura que ya tiene; si es PNG se rehace en el mismo sitio, para que las direcciones
	 * que el navegador recuerda sigan valiendo
	 */
	Derived derive(String bucket, String key, BufferedImage image, boolean jpeg, long size, String thumb) {
		int side = Math.max(image.getWidth(), image.getHeight());
		if (thumb == null ? side > THUMB_SIZE || !jpeg : !jpeg) {
			// Un PNG que ya es pequeño solo cambia si de verdad pesa menos
			long limit = thumb != null || side > THUMB_SIZE ? Long.MAX_VALUE : size * 4 / 5;
			String made = store(bucket, thumb, "thumbs/", key, Thumbnail.of(image, THUMB_SIZE), limit);
			thumb = made != null ? made : thumb;
		}
		String small = side > SMALL_SIZE
				? store(bucket, null, "small/", key, Thumbnail.of(image, SMALL_SIZE), Long.MAX_VALUE) : null;
		return new Derived(thumb, small != null ? small : thumb != null ? thumb : key);
	}

	private String store(String bucket, String at, String folder, String key, Thumbnail made, long limit) {
		if (made == null || made.bytes().length > limit) {
			return null;
		}
		String to = at != null ? at : folder + key.substring(0, key.lastIndexOf('.')) + made.extension();
		storage.put(bucket, to, made.bytes(), made.contentType());
		return to;
	}

	@PreDestroy
	void stop() {
		executor.shutdownNow();
	}

}
