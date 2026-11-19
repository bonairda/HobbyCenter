package com.hobbycenter.content.internal;

import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Imagen de la galería de un item (fichero del módulo Files). */
@Entity
@Table(name = "item_images")
class ItemImage {

	enum Kind {

		COVER, SCREENSHOT, ART, PHOTO

	}

	record Data(UUID fileId, Kind kind) {
	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID fileId;

	@Enumerated(EnumType.STRING)
	private Kind kind;

	private int sortOrder;

	protected ItemImage() {
	}

	ItemImage(UUID fileId, Kind kind, int sortOrder) {
		this.fileId = fileId;
		this.kind = kind;
		this.sortOrder = sortOrder;
	}

	UUID getFileId() {
		return fileId;
	}

	Kind getKind() {
		return kind;
	}

}
