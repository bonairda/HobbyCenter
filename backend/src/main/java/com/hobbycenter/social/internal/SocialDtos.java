package com.hobbycenter.social.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.hobbycenter.identity.UserDirectory.PublicUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** DTOs de la API de actividad. */
final class SocialDtos {

	private SocialDtos() {
	}

	record UserRef(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame) {

		static UserRef of(PublicUser u) {
			return new UserRef(u.username(), u.displayName(),
					u.avatarFileId() == null ? null : com.hobbycenter.files.FileCatalog.thumbUrl(u.avatarFileId()),
					u.avatarFrame());
		}

	}

	record ActivityItemRef(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String contentType,
			String coverUrl) {
	}

	record ActivityListRef(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name) {
	}

	/** Topic de una comunidad pública (verbo POSTED_TOPIC). */
	record ActivityTopicRef(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String communitySlug, @Schema(requiredMode = REQUIRED) String communityName) {
	}

	/**
	 * @param verb ADDED_TO_COLLECTION, ADDED_TO_WISHLIST, TRACKING_CHANGED, CREATED_LIST, FOLLOWED, POSTED_TOPIC o REVIEWED
	 * @param item / user / list objeto de la actividad según el verbo
	 * @param reactions recuento por tipo (LIKE, LOVE, FIRE, LAUGH, WOW)
	 * @param canDelete el visitante es el autor
	 * @param groupCount cuántos items junta («añadió 12 cartas»); 1 si es uno solo
	 * @param groupItems algunos de los demás, para enseñar sus portadas
	 */
	record ActivityView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UserRef actor,
			@Schema(requiredMode = REQUIRED) String verb, @Schema(requiredMode = REQUIRED) Instant createdAt,
			ActivityItemRef item, UserRef user, ActivityListRef list, ActivityTopicRef topic, String statusLabel,
			@Schema(requiredMode = REQUIRED) Map<String, Integer> reactions, String myReaction,
			@Schema(requiredMode = REQUIRED) int commentCount, @Schema(requiredMode = REQUIRED) boolean canDelete,
			@Schema(requiredMode = REQUIRED) int groupCount, @Schema(requiredMode = REQUIRED) List<ActivityItemRef> groupItems) {
	}

	/** @param nextCursor null si no hay más */
	record ActivityPage(@Schema(requiredMode = REQUIRED) List<ActivityView> content, String nextCursor) {
	}

	record CommentView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UserRef author,
			@Schema(requiredMode = REQUIRED) String body, UUID parentId,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) boolean canDelete) {
	}

	record CommentRequest(String body, UUID parentId) {
	}

	record ReactionRequest(String reaction) {
	}

}
