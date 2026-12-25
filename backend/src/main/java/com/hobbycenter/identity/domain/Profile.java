package com.hobbycenter.identity.domain;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "profiles")
@EntityListeners(AuditingEntityListener.class)
public class Profile implements Persistable<UUID> {

	@Id
	private UUID userId;

	private String displayName;

	private String bio;

	private UUID avatarFileId;

	private UUID bannerFileId;

	/** Marco de la foto, de los que dan los logros (ADR-314); null = sin marco. */
	private String avatarFrame;

	private String location;

	@Enumerated(EnumType.STRING)
	private ProfileVisibility visibility = ProfileVisibility.PUBLIC;

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	@Version
	private Integer version;

	protected Profile() {
	}

	public Profile(UUID userId, String displayName) {
		this.userId = userId;
		this.displayName = displayName;
	}

	public void update(String displayName, String bio, String location, ProfileVisibility visibility) {
		this.displayName = displayName;
		this.bio = bio;
		this.location = location;
		this.visibility = visibility;
	}

	public void updateLook(UUID avatarFileId, UUID bannerFileId, String avatarFrame) {
		this.avatarFileId = avatarFileId;
		this.bannerFileId = bannerFileId;
		this.avatarFrame = avatarFrame;
	}

	public void clearPersonalData() {
		this.displayName = null;
		this.bio = null;
		this.location = null;
		this.avatarFileId = null;
		this.bannerFileId = null;
		this.avatarFrame = null;
		this.visibility = ProfileVisibility.PRIVATE;
	}

	@Override
	public UUID getId() {
		return userId;
	}

	@Override
	public boolean isNew() {
		return version == null;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getBio() {
		return bio;
	}

	public UUID getBannerFileId() {
		return bannerFileId;
	}

	public String getAvatarFrame() {
		return avatarFrame;
	}

	public UUID getAvatarFileId() {
		return avatarFileId;
	}

	public String getLocation() {
		return location;
	}

	public ProfileVisibility getVisibility() {
		return visibility;
	}

}
