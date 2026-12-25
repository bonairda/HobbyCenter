package com.hobbycenter.community.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** DTOs de la API de comunidades. */
final class CommunityDtos {

	private CommunityDtos() {
	}

	record CommunityUserRef(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame) {
	}

	/** @param role / status del visitante (null si no es miembro) */
	record CommunityMembershipView(@Schema(requiredMode = REQUIRED) String role, @Schema(requiredMode = REQUIRED) String status) {
	}

	/**
	 * @param topicCount temas abiertos y {@code lastPostAt} última actividad; en una privada, solo para
	 * sus miembros (0 y null para el resto)
	 */
	record CommunitySummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String description, String hobby, String hobbyName,
			@Schema(requiredMode = REQUIRED) String visibility, @Schema(requiredMode = REQUIRED) int memberCount,
			CommunityMembershipView membership, String avatarUrl, String section, String bannerUrl,
			@Schema(requiredMode = REQUIRED) long topicCount, Instant lastPostAt) {
	}

	/** Un tema con actividad reciente y la comunidad en la que está (ADR-176). */
	record RecentTopicView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String communitySlug, @Schema(requiredMode = REQUIRED) String communityName,
			CommunityUserRef author, @Schema(requiredMode = REQUIRED) int replies,
			@Schema(requiredMode = REQUIRED) Instant lastPostAt, String excerpt) {
	}

	record ForumView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) int sortOrder,
			@Schema(requiredMode = REQUIRED) long topicCount, Instant lastPostAt) {
	}

	/**
	 * @param canRead el visitante puede ver foros y topics
	 * @param canPost puede abrir topics y responder
	 * @param canModerate es dueño/moderador (o moderación de la plataforma)
	 * @param isOwner es el dueño
	 */
	record CommunityView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String description, String hobby, String hobbyName,
			@Schema(requiredMode = REQUIRED) String visibility, @Schema(requiredMode = REQUIRED) int memberCount,
			@Schema(requiredMode = REQUIRED) CommunityUserRef owner, CommunityMembershipView membership,
			@Schema(requiredMode = REQUIRED) List<ForumView> forums, @Schema(requiredMode = REQUIRED) boolean canRead,
			@Schema(requiredMode = REQUIRED) boolean canPost, @Schema(requiredMode = REQUIRED) boolean canModerate,
			@Schema(requiredMode = REQUIRED) boolean isOwner, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) int version, String avatarUrl, String bannerUrl) {
	}

	/**
	 * @param avatarFileId imagen subida con propósito AVATAR por quien edita
	 * @param removeAvatar quita la imagen actual
	 * @param bannerFileId imagen de cabecera subida con propósito BANNER por quien edita
	 * @param removeBanner quita la cabecera actual
	 * @param section al crearla, obligatoria si el hobby se divide (p. ej. el juego de cartas, ADR-124)
	 */
	record CommunityRequest(String name, String slug, String description, String hobby, String visibility,
			UUID avatarFileId, Boolean removeAvatar, UUID bannerFileId, Boolean removeBanner, String section) {
	}

	record CommunityMemberView(@Schema(requiredMode = REQUIRED) CommunityUserRef user, @Schema(requiredMode = REQUIRED) String role,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) Instant joinedAt) {
	}

	/** @param role MEMBER o MODERATOR (solo el dueño); status ACTIVE (aprobar/readmitir) o BANNED */
	record MemberUpdateRequest(String role, String status) {
	}

	record ForumRequest(String name, String description, Integer sortOrder) {
	}

	/** @param forumIds todos los foros de la comunidad en el orden deseado */
	record ForumOrderRequest(@Schema(requiredMode = REQUIRED) List<UUID> forumIds) {
	}

	/** Resultado de buscar en los foros de una comunidad: un post (el inicial si coincide el título). */
	record CommunitySearchHitView(@Schema(requiredMode = REQUIRED) UUID topicId,
			@Schema(requiredMode = REQUIRED) String topicTitle, @Schema(requiredMode = REQUIRED) String forumName,
			@Schema(requiredMode = REQUIRED) UUID postId, @Schema(requiredMode = REQUIRED) String excerpt,
			CommunityUserRef author, @Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	record TopicSummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) CommunityUserRef author, @Schema(requiredMode = REQUIRED) boolean pinned,
			@Schema(requiredMode = REQUIRED) boolean locked, @Schema(requiredMode = REQUIRED) int replies,
			@Schema(requiredMode = REQUIRED) Instant lastPostAt, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) boolean unread, @Schema(requiredMode = REQUIRED) int score,
			@Schema(requiredMode = REQUIRED) boolean solved, String excerpt) {
	}

	record ForumPageView(@Schema(requiredMode = REQUIRED) ForumView forum,
			@Schema(requiredMode = REQUIRED) CommunitySummaryView community,
			@Schema(requiredMode = REQUIRED) List<TopicSummaryView> topics, @Schema(requiredMode = REQUIRED) int page,
			@Schema(requiredMode = REQUIRED) long total, @Schema(requiredMode = REQUIRED) boolean canPost) {
	}

	/**
	 * @param hidden el autor y el visitante tienen un bloqueo: no se muestra el texto
	 * @param deleted borrado (sin texto)
	 */
	record CommunityPostView(@Schema(requiredMode = REQUIRED) UUID id, CommunityUserRef author, String body, UUID replyToId,
			String replyToAuthor, @Schema(requiredMode = REQUIRED) Instant createdAt, Instant editedAt,
			@Schema(requiredMode = REQUIRED) boolean deleted, @Schema(requiredMode = REQUIRED) boolean hidden,
			@Schema(requiredMode = REQUIRED) boolean canEdit, @Schema(requiredMode = REQUIRED) boolean canDelete,
			@Schema(requiredMode = REQUIRED) int score, @Schema(requiredMode = REQUIRED) int myVote,
			@Schema(requiredMode = REQUIRED) boolean canVote, @Schema(requiredMode = REQUIRED) boolean solution) {
	}

	/** Respuesta marcada como solución, para mostrarla bajo la pregunta (ADR-079). */
	record SolutionView(@Schema(requiredMode = REQUIRED) UUID postId, CommunityUserRef author, String excerpt,
			@Schema(requiredMode = REQUIRED) int page) {
	}

	/** @param value 1 (a favor), -1 (en contra) o 0 (quitar el voto) */
	record VoteRequest(int value) {
	}

	record VoteView(@Schema(requiredMode = REQUIRED) int score, @Schema(requiredMode = REQUIRED) int myVote) {
	}

	/** @param postId respuesta que resuelve el tema (null para quitarla) */
	record SolutionRequest(UUID postId) {
	}

	record TopicView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) CommunityUserRef author, @Schema(requiredMode = REQUIRED) boolean pinned,
			@Schema(requiredMode = REQUIRED) boolean locked, @Schema(requiredMode = REQUIRED) ForumView forum,
			@Schema(requiredMode = REQUIRED) CommunitySummaryView community,
			@Schema(requiredMode = REQUIRED) List<CommunityPostView> posts, @Schema(requiredMode = REQUIRED) int page,
			@Schema(requiredMode = REQUIRED) int totalPages, @Schema(requiredMode = REQUIRED) boolean canReply,
			@Schema(requiredMode = REQUIRED) boolean canModerate, @Schema(requiredMode = REQUIRED) boolean canEditTitle,
			UUID firstUnreadPostId, @Schema(requiredMode = REQUIRED) int score, SolutionView solution,
			@Schema(requiredMode = REQUIRED) boolean canMarkSolution) {
	}

	record TopicRequest(String title, String body) {
	}

	/** @param forumId mover a otro foro de la misma comunidad (moderación) */
	record TopicUpdateRequest(String title, Boolean pinned, Boolean locked, UUID forumId) {
	}

	record PostRequest(String body, UUID replyToId) {
	}

	record CreatedTopicView(@Schema(requiredMode = REQUIRED) UUID id) {
	}

}
