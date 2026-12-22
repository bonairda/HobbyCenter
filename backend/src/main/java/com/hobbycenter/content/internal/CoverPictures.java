package com.hobbycenter.content.internal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;

/** Lo que se parecen dos portadas, para desempatar posibles duplicados (ADR-235). Lee la miniatura. */
@Component
class CoverPictures {

	private static final Logger log = LoggerFactory.getLogger(CoverPictures.class);

	/** Huellas recientes: la de un item se compara con las de todos sus candidatos. */
	private static final int KEEP = 500;

	private final FileCatalog files;

	private final Map<UUID, Optional<byte[]>> recent = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<UUID, Optional<byte[]>> eldest) {
			return size() > KEEP;
		}
	});

	CoverPictures(FileCatalog files) {
		this.files = files;
	}

	/** De 0 a 1; -1 si a uno le falta la portada o no se puede leer. */
	double similarity(UUID a, UUID b) {
		if (a == null || b == null) {
			return -1;
		}
		if (a.equals(b)) {
			return 1;
		}
		Optional<byte[]> left = print(a);
		Optional<byte[]> right = left.isEmpty() ? left : print(b);
		return right.isEmpty() ? -1 : Math.max(0, CardPicture.similarity(left.get(), right.get()));
	}

	private Optional<byte[]> print(UUID fileId) {
		Optional<byte[]> known = recent.get(fileId);
		if (known == null) {
			known = read(fileId);
			recent.put(fileId, known);
		}
		return known;
	}

	private Optional<byte[]> read(UUID fileId) {
		try {
			byte[] bytes = files.previewBytes(fileId).orElse(null);
			BufferedImage image = bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
			return image == null ? Optional.empty() : Optional.of(CardPicture.describe(CardPicture.Pixels.of(image), WHOLE, CardPicture.FINE));
		}
		catch (Exception e) {
			log.debug("No se pudo leer la portada {}: {}", fileId, e.toString());
			return Optional.empty();
		}
	}

	private static final double[] WHOLE = { 0.02, 0.02, 0.98, 0.98 };

}
