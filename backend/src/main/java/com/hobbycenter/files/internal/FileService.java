package com.hobbycenter.files.internal;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.entitlements.EntitlementRequiredException;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.ImageStore;
import com.hobbycenter.files.ObjectStorage;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Subida y lectura de ficheros. Solo se aceptan imágenes (JPEG, PNG, GIF, WebP): el
 * tipo se detecta por los primeros bytes, no por lo que declara el cliente. Cada usuario
 * tiene una cuota ({@code files.max_storage_mb}) y un máximo de subidas por hora; de las
 * imágenes grandes se guarda además una miniatura de 480 px para listados.
 */
@Service
class FileService implements FileCatalog, ImageStore {

	private final StoredFileRepository files;

	private final ObjectStorage storage;

	private final FilesProperties props;

	private final EntitlementService entitlements;

	private final Clock clock;

	static final int THUMB_SIZE = 480;

	FileService(StoredFileRepository files, ObjectStorage storage, FilesProperties props,
			EntitlementService entitlements, Clock clock) {
		this.files = files;
		this.storage = storage;
		this.props = props;
		this.entitlements = entitlements;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<StoredFile> find(UUID id) {
		return files.findLive(id).map(StoredFileEntity::toStoredFile);
	}

	@Override
	public Optional<byte[]> previewBytes(UUID id) {
		return files.findLive(id).map(file -> {
			String key = file.getThumbKey() != null ? file.getThumbKey() : file.getObjectKey();
			return storage.get(file.getBucket(), key);
		});
	}

	@Override
	@Transactional
	public UUID storeImage(UUID ownerId, FilePurpose purpose, String name, byte[] content) {
		return uploadImage(ownerId == null ? SYSTEM_OWNER : ownerId, purpose, name, content).getId();
	}

	@Transactional
	StoredFileEntity uploadImage(UUID ownerId, FilePurpose purpose, String originalName, byte[] content) {
		if (purpose != FilePurpose.ITEM_IMAGE && purpose != FilePurpose.AVATAR && purpose != FilePurpose.BANNER
				&& purpose != FilePurpose.LISTING_PHOTO && purpose != FilePurpose.SUPPORT
				&& purpose != FilePurpose.COPY_PHOTO) {
			throw ApiException.badRequest("unsupported-purpose", "Purpose not supported yet: " + purpose);
		}
		if (content.length == 0) {
			throw ApiException.badRequest("empty-file", "The file is empty");
		}
		if (content.length > props.maxImageSize().toBytes()) {
			throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "file-too-large",
					"Maximum size is " + props.maxImageSize().toMegabytes() + " MB");
		}
		if (!SYSTEM_OWNER.equals(ownerId)) {
			checkQuota(ownerId, content.length);
		}
		ImageKind kind = ImageKind.detect(content)
			.orElseThrow(() -> ApiException.badRequest("unsupported-file-type", "Only JPEG, PNG, GIF and WebP images"));
		Integer width = null;
		Integer height = null;
		BufferedImage image = null;
		if (kind != ImageKind.WEBP) {
			image = read(content);
			width = image.getWidth();
			height = image.getHeight();
		}
		String key = purpose.name().toLowerCase(Locale.ROOT).replace('_', '-') + "/" + Ids.newId() + "." + kind.extension;
		storage.put(props.bucket(), key, content, kind.contentType);
		StoredFileEntity file = new StoredFileEntity(ownerId, props.bucket(), key, trim(originalName), kind.contentType,
				content.length, sha256(content), width, height, purpose, StoredFileEntity.Visibility.PUBLIC);
		if (image != null) {
			file.setThumbKey(storeThumbnail(key, image, kind));
		}
		return files.save(file);
	}

	/** Cuota del plan ({@code files.max_storage_mb}) y máximo de subidas por hora. */
	private void checkQuota(UUID ownerId, long size) {
		Long limitMb = entitlements.limit(ownerId, "files.max_storage_mb");
		if (limitMb != null && files.usedBytes(ownerId) + size > limitMb * 1024 * 1024) {
			throw new EntitlementRequiredException("files.max_storage_mb", limitMb);
		}
		if (files.uploadsSince(ownerId, clock.instant().minus(Duration.ofHours(1))) >= props.maxUploadsPerHour()) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited",
					"Maximum " + props.maxUploadsPerHour() + " uploads per hour");
		}
	}

	/**
	 * Guarda una miniatura (lado mayor {@value #THUMB_SIZE} px) si la imagen es más grande.
	 * PNG y GIF se guardan como PNG (transparencia); JPEG como JPEG.
	 * @return clave de la miniatura o null si no hace falta o no se pudo generar
	 */
	String storeThumbnail(String key, BufferedImage image, ImageKind kind) {
		int w = image.getWidth();
		int h = image.getHeight();
		if (Math.max(w, h) <= THUMB_SIZE) {
			return null;
		}
		double scale = (double) THUMB_SIZE / Math.max(w, h);
		int tw = Math.max(1, (int) Math.round(w * scale));
		int th = Math.max(1, (int) Math.round(h * scale));
		boolean png = kind != ImageKind.JPEG;
		BufferedImage thumb = new BufferedImage(tw, th, png ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		Graphics2D g = thumb.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.drawImage(image, 0, 0, tw, th, null);
		}
		finally {
			g.dispose();
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			if (!ImageIO.write(thumb, png ? "png" : "jpg", out)) {
				return null;
			}
		}
		catch (IOException ex) {
			return null;
		}
		String thumbKey = "thumbs/" + key.substring(0, key.lastIndexOf('.')) + (png ? ".png" : ".jpg");
		storage.put(props.bucket(), thumbKey, out.toByteArray(), png ? "image/png" : "image/jpeg");
		return thumbKey;
	}

	/**
	 * URL firmada para descargar el fichero; los privados solo los ve su dueño.
	 * @param thumb la miniatura si la tiene (si no, el original)
	 */
	@Transactional(readOnly = true)
	URI downloadUrl(UUID id, Optional<UUID> viewer, boolean thumb) {
		StoredFileEntity file = files.findLive(id).orElseThrow(() -> ApiException.notFound("File"));
		if (file.getVisibility() == StoredFileEntity.Visibility.PRIVATE
				&& !viewer.map(v -> v.equals(file.getOwnerId())).orElse(false)) {
			throw ApiException.notFound("File");
		}
		String key = thumb && file.getThumbKey() != null ? file.getThumbKey() : file.getObjectKey();
		return storage.presignedGet(file.getBucket(), key, props.urlValidity());
	}

	long urlValiditySeconds() {
		return props.urlValidity().toSeconds();
	}

	/** Más que cualquier foto de móvil; abrir una imagen gasta 4 bytes por punto. */
	static final long MAX_PIXELS = 50_000_000;

	/**
	 * Abre la imagen, mirando antes sus medidas: un fichero de pocos KB puede decir que mide 30.000 ×
	 * 30.000 y agotar la memoria del servidor al abrirlo (ADR-207).
	 */
	static BufferedImage read(byte[] content) {
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
			if (readers.hasNext()) {
				ImageReader reader = readers.next();
				try {
					reader.setInput(in, true, true);
					if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
						throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "image-too-large",
								"The image has too many pixels");
					}
				}
				finally {
					reader.dispose();
				}
			}
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(content));
			if (image == null) {
				throw ApiException.badRequest("invalid-image", "The image could not be read");
			}
			return image;
		}
		catch (IOException ex) {
			throw ApiException.badRequest("invalid-image", "The image could not be read");
		}
	}

	private static String trim(String name) {
		if (name == null) {
			return null;
		}
		String clean = name.replaceAll("[\\\\/\\p{Cntrl}]", "_");
		return clean.length() > 255 ? clean.substring(clean.length() - 255) : clean;
	}

	private static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	enum ImageKind {

		JPEG("image/jpeg", "jpg"), PNG("image/png", "png"), GIF("image/gif", "gif"), WEBP("image/webp", "webp");

		final String contentType;

		final String extension;

		ImageKind(String contentType, String extension) {
			this.contentType = contentType;
			this.extension = extension;
		}

		static Optional<ImageKind> detect(byte[] b) {
			if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
				return Optional.of(JPEG);
			}
			if (startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
				return Optional.of(PNG);
			}
			if (startsWith(b, 0, 'G', 'I', 'F', '8')) {
				return Optional.of(GIF);
			}
			if (startsWith(b, 0, 'R', 'I', 'F', 'F') && startsWith(b, 8, 'W', 'E', 'B', 'P')) {
				return Optional.of(WEBP);
			}
			return Optional.empty();
		}

		private static boolean startsWith(byte[] b, int offset, int... prefix) {
			if (b.length < offset + prefix.length) {
				return false;
			}
			for (int i = 0; i < prefix.length; i++) {
				if ((b[offset + i] & 0xFF) != prefix[i]) {
					return false;
				}
			}
			return true;
		}

	}

}
