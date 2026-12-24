package com.hobbycenter.files.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.io.IOException;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/** Subida de ficheros y redirección a su URL firmada. */
@RestController
@RequestMapping("/api/v1/files")
class FilesController {

	private final FileService service;

	FilesController(FileService service) {
		this.service = service;
	}

	record FileView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String url,
			@Schema(requiredMode = REQUIRED) String contentType, @Schema(requiredMode = REQUIRED) long sizeBytes,
			Integer width, Integer height) {
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	FileView uploadFile(@RequestPart("file") MultipartFile file,
			@RequestParam(defaultValue = "ITEM_IMAGE") FilePurpose purpose) {
		byte[] content;
		try {
			content = file.getBytes();
		}
		catch (IOException ex) {
			throw ApiException.badRequest("invalid-file", "The file could not be read");
		}
		StoredFileEntity saved = service.uploadImage(CurrentUser.id(), purpose, file.getOriginalFilename(), content);
		return new FileView(saved.getId(), FileCatalog.url(saved.getId()), saved.getContentType(),
				saved.getSizeBytes(), saved.getWidth(), saved.getHeight());
	}

	/** 302 a la URL firmada de S3; el navegador la puede cachear casi toda su validez. */
	/** @param size {@code thumb} para la miniatura (480 px) o {@code small} para la pequeña (320 px), si existen */
	@GetMapping("/{id}")
	ResponseEntity<Void> downloadFile(@PathVariable UUID id, @RequestParam(required = false) String size) {
		long maxAge = Math.max(0, service.urlValiditySeconds() - 300);
		return ResponseEntity.status(HttpStatus.FOUND)
			.location(service.downloadUrl(id, CurrentUser.idIfPresent(), switch (size) {
				case "thumb" -> FileService.Size.THUMB;
				case "small" -> FileService.Size.SMALL;
				case null, default -> FileService.Size.ORIGINAL;
			}))
			.cacheControl(CacheControl.maxAge(java.time.Duration.ofSeconds(maxAge)).cachePrivate())
			.build();
	}

}
