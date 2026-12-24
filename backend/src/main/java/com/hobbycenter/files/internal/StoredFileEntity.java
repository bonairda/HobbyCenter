package com.hobbycenter.files.internal;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.files.FileCatalog.StoredFile;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Metadatos de un fichero guardado en S3. */
@Entity
@Table(name = "files")
@EntityListeners(AuditingEntityListener.class)
class StoredFileEntity {

	enum Visibility {

		PUBLIC, PRIVATE

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID ownerId;

	private String bucket;

	private String objectKey;

	private String originalName;

	private String contentType;

	private long sizeBytes;

	private String checksumSha256;

	private Integer width;

	private Integer height;

	@Enumerated(EnumType.STRING)
	private FilePurpose purpose;

	@Enumerated(EnumType.STRING)
	private Visibility visibility;

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	private Instant deletedAt;

	/** Miniatura (máx. 480 px), si se pudo generar. */
	private String thumbKey;

	/** Lo que se sirve en pequeño (máx. 320 px); null: aún no se ha mirado (ADR-285). */
	private String smallKey;

	protected StoredFileEntity() {
	}

	StoredFileEntity(UUID ownerId, String bucket, String objectKey, String originalName, String contentType,
			long sizeBytes, String checksumSha256, Integer width, Integer height, FilePurpose purpose,
			Visibility visibility) {
		this.ownerId = ownerId;
		this.bucket = bucket;
		this.objectKey = objectKey;
		this.originalName = originalName;
		this.contentType = contentType;
		this.sizeBytes = sizeBytes;
		this.checksumSha256 = checksumSha256;
		this.width = width;
		this.height = height;
		this.purpose = purpose;
		this.visibility = visibility;
	}

	String getThumbKey() {
		return thumbKey;
	}

	void setThumbKey(String thumbKey) {
		this.thumbKey = thumbKey;
	}

	String getSmallKey() {
		return smallKey;
	}

	void setSmallKey(String smallKey) {
		this.smallKey = smallKey;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
	}

	StoredFile toStoredFile() {
		return new StoredFile(id, ownerId, purpose, visibility == Visibility.PUBLIC, contentType, width, height);
	}

	UUID getId() {
		return id;
	}

	UUID getOwnerId() {
		return ownerId;
	}

	String getBucket() {
		return bucket;
	}

	String getObjectKey() {
		return objectKey;
	}

	String getContentType() {
		return contentType;
	}

	long getSizeBytes() {
		return sizeBytes;
	}

	Integer getWidth() {
		return width;
	}

	Integer getHeight() {
		return height;
	}

	FilePurpose getPurpose() {
		return purpose;
	}

	Visibility getVisibility() {
		return visibility;
	}

}
