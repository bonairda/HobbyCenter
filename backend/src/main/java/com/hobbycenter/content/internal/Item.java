package com.hobbycenter.content.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Item del catálogo. Sus atributos dinámicos validan contra el schema publicado
 * de su tipo en la versión {@code schemaVersion} (ADR-004, ADR-032).
 */
@Entity
@Table(name = "items")
@EntityListeners(AuditingEntityListener.class)
class Item {

	enum Origin {

		ADMIN, INTEGRATION, USER

	}

	enum Status {

		PENDING_REVIEW, PUBLISHED, REJECTED, MERGED

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID hobbyId;

	private UUID contentTypeId;

	private int schemaVersion;

	private String title;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> titleI18n = new HashMap<>();

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> descriptionI18n = new HashMap<>();

	private String slug;

	private String description;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> attributes = new HashMap<>();

	private UUID coverFileId;

	private LocalDate releaseDate;

	@Enumerated(EnumType.STRING)
	private Origin origin;

	@Enumerated(EnumType.STRING)
	private Status status;

	private UUID mergedIntoId;

	/** Nota media de las reseñas (la mantiene Engagement por JDBC; aquí solo se lee). */
	@jakarta.persistence.Column(name = "rating_avg", insertable = false, updatable = false)
	private java.math.BigDecimal ratingAvg;

	@jakarta.persistence.Column(name = "rating_count", insertable = false, updatable = false)
	private Integer ratingCount;

	private String reviewNote;

	private UUID reviewedBy;

	private Instant reviewedAt;

	@ElementCollection
	@CollectionTable(name = "item_categories", joinColumns = @JoinColumn(name = "item_id"))
	@Column(name = "category_id")
	private Set<UUID> categoryIds = new LinkedHashSet<>();

	@ElementCollection
	@CollectionTable(name = "item_tags", joinColumns = @JoinColumn(name = "item_id"))
	@Column(name = "tag_id")
	private Set<UUID> tagIds = new LinkedHashSet<>();

	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
	@JoinColumn(name = "item_id", nullable = false)
	@OrderBy("sortOrder")
	private List<ItemImage> images = new ArrayList<>();

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	private Instant deletedAt;

	@Version
	private int version;

	protected Item() {
	}

	Item(UUID hobbyId, UUID contentTypeId, String slug, Origin origin, Status status) {
		this.hobbyId = hobbyId;
		this.contentTypeId = contentTypeId;
		this.slug = slug;
		this.origin = origin;
		this.status = status;
	}

	/** Datos editables (ya validados por el servicio). */
	record Data(String title, Map<String, String> titleI18n, String description, Map<String, Object> attributes,
			int schemaVersion, LocalDate releaseDate, UUID coverFileId, Set<UUID> categoryIds, Set<UUID> tagIds,
			List<ItemImage.Data> images, Map<String, String> descriptionI18n) {
	}

	void apply(Data d) {
		this.title = d.title();
		this.titleI18n = new HashMap<>(d.titleI18n());
		this.description = d.description();
		this.descriptionI18n = new HashMap<>(d.descriptionI18n() == null ? Map.of() : d.descriptionI18n());
		this.attributes = new HashMap<>(d.attributes());
		this.schemaVersion = d.schemaVersion();
		this.releaseDate = d.releaseDate();
		this.coverFileId = d.coverFileId();
		this.categoryIds.clear();
		this.categoryIds.addAll(d.categoryIds());
		this.tagIds.clear();
		this.tagIds.addAll(d.tagIds());
		this.images.clear();
		int order = 0;
		for (ItemImage.Data image : d.images()) {
			this.images.add(new ItemImage(image.fileId(), image.kind(), order++));
		}
	}

	void publish(UUID moderator, Instant now) {
		this.status = Status.PUBLISHED;
		this.reviewNote = null;
		review(moderator, now);
	}

	void reject(String reason, UUID moderator, Instant now) {
		this.status = Status.REJECTED;
		this.reviewNote = reason;
		review(moderator, now);
	}

	void mergeInto(UUID target, UUID moderator, Instant now) {
		this.status = Status.MERGED;
		this.mergedIntoId = target;
		review(moderator, now);
	}

	/** Un autor que edita su propuesta rechazada la vuelve a enviar a revisión. */
	void resubmit() {
		this.status = Status.PENDING_REVIEW;
	}

	private void review(UUID moderator, Instant now) {
		this.reviewedBy = moderator;
		this.reviewedAt = now;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
	}

	boolean isPublished() {
		return status == Status.PUBLISHED;
	}

	UUID getId() {
		return id;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	UUID getContentTypeId() {
		return contentTypeId;
	}

	int getSchemaVersion() {
		return schemaVersion;
	}

	String getTitle() {
		return title;
	}

	Map<String, String> getTitleI18n() {
		return titleI18n;
	}

	Map<String, String> getDescriptionI18n() {
		return descriptionI18n;
	}

	String getSlug() {
		return slug;
	}

	String getDescription() {
		return description;
	}

	Map<String, Object> getAttributes() {
		return attributes;
	}

	UUID getCoverFileId() {
		return coverFileId;
	}

	LocalDate getReleaseDate() {
		return releaseDate;
	}

	Origin getOrigin() {
		return origin;
	}

	Status getStatus() {
		return status;
	}

	UUID getMergedIntoId() {
		return mergedIntoId;
	}

	String getReviewNote() {
		return reviewNote;
	}

	Set<UUID> getCategoryIds() {
		return categoryIds;
	}

	Set<UUID> getTagIds() {
		return tagIds;
	}

	List<ItemImage> getImages() {
		return images;
	}

	java.math.BigDecimal getRatingAvg() {
		return ratingAvg;
	}

	int getRatingCount() {
		return ratingCount == null ? 0 : ratingCount;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

	UUID getCreatedBy() {
		return createdBy;
	}

	Instant getDeletedAt() {
		return deletedAt;
	}

	int getVersion() {
		return version;
	}

}
