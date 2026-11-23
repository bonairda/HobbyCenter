package com.hobbycenter.files.internal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.ImageStore;
import com.hobbycenter.files.ObjectStorage;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Subida y lectura de ficheros. Solo se aceptan imágenes (JPEG, PNG, GIF, WebP): el
 * tipo se detecta por los primeros bytes, no por lo que declara el cliente.
 */
@Service
class FileService implements FileCatalog, ImageStore {

	private final StoredFileRepository files;

	private final ObjectStorage storage;

	private final FilesProperties props;

	FileService(StoredFileRepository files, ObjectStorage storage, FilesProperties props) {
		this.files = files;
		this.storage = storage;
		this.props = props;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<StoredFile> find(UUID id) {
		return files.findLive(id).map(StoredFileEntity::toStoredFile);
	}

	@Override
	@Transactional
	public UUID storeImage(UUID ownerId, FilePurpose purpose, String name, byte[] content) {
		return uploadImage(ownerId == null ? SYSTEM_OWNER : ownerId, purpose, name, content).getId();
	}

	@Transactional
	StoredFileEntity uploadImage(UUID ownerId, FilePurpose purpose, String originalName, byte[] content) {
		if (purpose != FilePurpose.ITEM_IMAGE && purpose != FilePurpose.AVATAR && purpose != FilePurpose.BANNER
				&& purpose != FilePurpose.LISTING_PHOTO) {
			throw ApiException.badRequest("unsupported-purpose", "Purpose not supported yet: " + purpose);
		}
		if (content.length == 0) {
			throw ApiException.badRequest("empty-file", "The file is empty");
		}
		if (content.length > props.maxImageSize().toBytes()) {
			throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "file-too-large",
					"Maximum size is " + props.maxImageSize().toMegabytes() + " MB");
		}
		ImageKind kind = ImageKind.detect(content)
			.orElseThrow(() -> ApiException.badRequest("unsupported-file-type", "Only JPEG, PNG, GIF and WebP images"));
		Integer width = null;
		Integer height = null;
		if (kind != ImageKind.WEBP) {
			BufferedImage image = read(content);
			width = image.getWidth();
			height = image.getHeight();
		}
		String key = purpose.name().toLowerCase(Locale.ROOT).replace('_', '-') + "/" + Ids.newId() + "." + kind.extension;
		storage.put(props.bucket(), key, content, kind.contentType);
		StoredFileEntity file = new StoredFileEntity(ownerId, props.bucket(), key, trim(originalName), kind.contentType,
				content.length, sha256(content), width, height, purpose, StoredFileEntity.Visibility.PUBLIC);
		return files.save(file);
	}

	/** URL firmada para descargar el fichero; los privados solo los ve su dueño. */
	@Transactional(readOnly = true)
	URI downloadUrl(UUID id, Optional<UUID> viewer) {
		StoredFileEntity file = files.findLive(id).orElseThrow(() -> ApiException.notFound("File"));
		if (file.getVisibility() == StoredFileEntity.Visibility.PRIVATE
				&& !viewer.map(v -> v.equals(file.getOwnerId())).orElse(false)) {
			throw ApiException.notFound("File");
		}
		return storage.presignedGet(file.getBucket(), file.getObjectKey(), props.urlValidity());
	}

	long urlValiditySeconds() {
		return props.urlValidity().toSeconds();
	}

	private static BufferedImage read(byte[] content) {
		try {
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
