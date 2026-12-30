package com.hobbycenter.collection.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Relación de un usuario con un item: en colección, en wishlist y/o con estado de
 * seguimiento. Una por (usuario, item); si se queda sin ninguna de las tres se borra.
 */
@Entity
@Table(name = "user_items")
@EntityListeners(AuditingEntityListener.class)
class UserItem {

	enum Condition {

		MINT, NEAR_MINT, GOOD, PLAYED, POOR

	}

	enum Visibility {

		PUBLIC, PRIVATE

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID userId;

	private UUID itemId;

	private UUID hobbyId;

	/** Edición o variante de la copia (ADR-099); sin FK: la edición es de Content. */
	private UUID editionId;

	/** La persona lo ofrece para intercambiar (ADR-104); solo con el item en la colección. */
	private boolean forTrade;

	/** La llevo a vender (ADR-232). Solo lo ve su dueño. */
	private boolean forSale;

	/** Copias por idioma (ADR-189); solo en las cartas. */
	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Integer> languages = new HashMap<>();

	/** Dónde la guarda (ADR-249). */
	@Column(length = 60)
	private String location;

	private UUID contentTypeId;

	private boolean inCollection;

	private boolean inWishlist;

	private Short wishlistPriority;

	private String trackingStatus;

	/** Desde cuándo tiene ese estado; null, no se sabe (ADR-382). */
	private Instant statusSince;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> progress = new HashMap<>();

	private int quantity = 1;

	@Enumerated(EnumType.STRING)
	@Column(name = "condition")
	private Condition condition;

	private LocalDate acquiredAt;

	private Long purchasePriceCents;

	private String currency;

	private Short personalRating;

	private String notes;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> customAttributes = new HashMap<>();

	@Enumerated(EnumType.STRING)
	private Visibility visibility;

	private LocalDate startedAt;

	private LocalDate finishedAt;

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

	protected UserItem() {
	}

	UserItem(UUID userId, UUID itemId, UUID hobbyId, UUID contentTypeId) {
		this.userId = userId;
		this.itemId = itemId;
		this.hobbyId = hobbyId;
		this.contentTypeId = contentTypeId;
	}

	/** Estado completo ya validado por el servicio. */
	record State(boolean inCollection, boolean inWishlist, Short wishlistPriority, String trackingStatus,
			Map<String, Object> progress, int quantity, Condition condition, LocalDate acquiredAt,
			Long purchasePriceCents, String currency, Short personalRating, String notes,
			Map<String, Object> customAttributes, Visibility visibility, LocalDate startedAt, LocalDate finishedAt) {
	}

	/** El mismo estado con otro progreso. */
	static State withProgress(State s, Map<String, Object> progress) {
		return new State(s.inCollection(), s.inWishlist(), s.wishlistPriority(), s.trackingStatus(), progress, s.quantity(),
				s.condition(), s.acquiredAt(), s.purchasePriceCents(), s.currency(), s.personalRating(), s.notes(),
				s.customAttributes(), s.visibility(), s.startedAt(), s.finishedAt());
	}

	/** El mismo estado con otra cantidad. */
	static State withQuantity(State s, int quantity) {
		return new State(s.inCollection(), s.inWishlist(), s.wishlistPriority(), s.trackingStatus(), s.progress(), quantity,
				s.condition(), s.acquiredAt(), s.purchasePriceCents(), s.currency(), s.personalRating(), s.notes(),
				s.customAttributes(), s.visibility(), s.startedAt(), s.finishedAt());
	}

	/** El mismo estado con otro día de compra. */
	static State withPurchaseDay(State s, LocalDate day) {
		return new State(s.inCollection(), s.inWishlist(), s.wishlistPriority(), s.trackingStatus(), s.progress(), s.quantity(),
				s.condition(), day, s.purchasePriceCents(), s.currency(), s.personalRating(), s.notes(), s.customAttributes(),
				s.visibility(), s.startedAt(), s.finishedAt());
	}

	/** El mismo estado con otra fecha de fin. */
	static State withFinish(State s, LocalDate finishedAt) {
		return new State(s.inCollection(), s.inWishlist(), s.wishlistPriority(), s.trackingStatus(), s.progress(), s.quantity(),
				s.condition(), s.acquiredAt(), s.purchasePriceCents(), s.currency(), s.personalRating(), s.notes(),
				s.customAttributes(), s.visibility(), s.startedAt(), finishedAt);
	}

	/** El mismo estado fuera de la lista de deseos. */
	static State withoutWish(State s) {
		return new State(s.inCollection(), false, null, s.trackingStatus(), s.progress(), s.quantity(), s.condition(),
				s.acquiredAt(), s.purchasePriceCents(), s.currency(), s.personalRating(), s.notes(), s.customAttributes(),
				s.visibility(), s.startedAt(), s.finishedAt());
	}

	State state() {
		return new State(inCollection, inWishlist, wishlistPriority, trackingStatus, progress, quantity, condition,
				acquiredAt, purchasePriceCents, currency, personalRating, notes, customAttributes, visibility,
				startedAt, finishedAt);
	}

	void apply(State s, Instant now) {
		if (!Objects.equals(this.trackingStatus, s.trackingStatus())) {
			this.statusSince = s.trackingStatus() == null ? null : now;
		}
		this.inCollection = s.inCollection();
		this.inWishlist = s.inWishlist();
		this.wishlistPriority = s.wishlistPriority();
		this.trackingStatus = s.trackingStatus();
		this.progress = new HashMap<>(s.progress());
		this.quantity = s.quantity();
		this.condition = s.condition();
		this.acquiredAt = s.acquiredAt();
		this.purchasePriceCents = s.purchasePriceCents();
		this.currency = s.currency();
		this.personalRating = s.personalRating();
		this.notes = s.notes();
		this.customAttributes = new HashMap<>(s.customAttributes());
		this.visibility = s.visibility();
		this.startedAt = s.startedAt();
		this.finishedAt = s.finishedAt();
	}

	boolean isEmpty() {
		return !inCollection && !inWishlist && trackingStatus == null;
	}

	/** Une la relación de un item fusionado en esta (la del item canónico). */
	void absorb(UserItem other) {
		this.inCollection |= other.inCollection;
		if (this.languages.isEmpty()) {
			this.languages = CardLanguages.fit(other.languages, quantity);
		}
		this.forTrade |= other.forTrade;
		this.forSale |= other.forSale;
		this.inWishlist |= other.inWishlist;
		if (this.location == null) {
			this.location = other.location;
		}
		if (this.trackingStatus == null) {
			this.trackingStatus = other.trackingStatus;
			this.statusSince = other.statusSince;
		}
		if (this.wishlistPriority == null) {
			this.wishlistPriority = other.wishlistPriority;
		}
		if (this.personalRating == null) {
			this.personalRating = other.personalRating;
		}
		if (this.notes == null) {
			this.notes = other.notes;
		}
	}

	void moveTo(UUID itemId) {
		this.itemId = itemId;
	}

	void markDeleted(Instant now) {
		this.deletedAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getUserId() {
		return userId;
	}

	UUID getItemId() {
		return itemId;
	}

	UUID getEditionId() {
		return editionId;
	}

	void setEditionId(UUID editionId) {
		this.editionId = editionId;
	}

	boolean isForSale() {
		return forSale;
	}

	void setForSale(boolean forSale) {
		this.forSale = forSale;
	}

	boolean isForTrade() {
		return forTrade;
	}

	void setForTrade(boolean forTrade) {
		this.forTrade = forTrade;
	}

	Map<String, Integer> getLanguages() {
		return languages;
	}

	String getLocation() {
		return location;
	}

	void setLocation(String location) {
		this.location = location;
	}

	void setLanguages(Map<String, Integer> languages) {
		this.languages = new HashMap<>(languages);
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	UUID getContentTypeId() {
		return contentTypeId;
	}

	boolean isInCollection() {
		return inCollection;
	}

	boolean isInWishlist() {
		return inWishlist;
	}

	Short getWishlistPriority() {
		return wishlistPriority;
	}

	String getTrackingStatus() {
		return trackingStatus;
	}

	Map<String, Object> getCustomAttributes() {
		return customAttributes;
	}

	Map<String, Object> getProgress() {
		return progress;
	}

	int getQuantity() {
		return quantity;
	}

	Condition getCondition() {
		return condition;
	}

	LocalDate getAcquiredAt() {
		return acquiredAt;
	}

	Long getPurchasePriceCents() {
		return purchasePriceCents;
	}

	String getCurrency() {
		return currency;
	}

	Short getPersonalRating() {
		return personalRating;
	}

	String getNotes() {
		return notes;
	}

	Visibility getVisibility() {
		return visibility;
	}

	LocalDate getStartedAt() {
		return startedAt;
	}

	LocalDate getFinishedAt() {
		return finishedAt;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

	int getVersion() {
		return version;
	}

}
