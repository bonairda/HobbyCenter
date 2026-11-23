package com.hobbycenter.engagement.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.engagement.internal.EngagementDtos.AchievementAdminView;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementRequest;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementsView;
import com.hobbycenter.engagement.internal.EngagementDtos.ItemReviewsView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewReplyRequest;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewReplyView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewRequest;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewView;
import com.hobbycenter.engagement.internal.EngagementDtos.UserStatsView;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.Parameter;

/** Reseñas, estadísticas y logros (ADR-049). */
@RestController
@RequestMapping("/api/v1")
class EngagementController {

	private final ReviewService reviews;

	private final AchievementService achievements;

	private final StatsService stats;

	private final ReviewInteractions interactions;

	EngagementController(ReviewService reviews, AchievementService achievements, StatsService stats,
			ReviewInteractions interactions) {
		this.interactions = interactions;
		this.reviews = reviews;
		this.achievements = achievements;
		this.stats = stats;
	}

	private static UUID viewer() {
		return CurrentUser.idIfPresent().orElse(null);
	}

	// --- Reseñas -----------------------------------------------------------------------------

	/** Resumen de notas, la reseña propia y una página de las demás (más recientes primero). */
	@GetMapping("/items/{id}/reviews")
	ItemReviewsView getItemReviews(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size,
			@Parameter(description = "recent (por defecto) o helpful (más votadas como útiles)") @RequestParam(required = false) String sort) {
		return reviews.itemReviews(id, viewer(), page, size, sort);
	}

	/** Marca una reseña ajena como útil (idempotente). */
	@PutMapping("/reviews/{id}/vote")
	ReviewView voteReview(@PathVariable UUID id) {
		return interactions.vote(id, CurrentUser.id());
	}

	@DeleteMapping("/reviews/{id}/vote")
	ReviewView unvoteReview(@PathVariable UUID id) {
		return interactions.unvote(id, CurrentUser.id());
	}

	@GetMapping("/reviews/{id}/replies")
	List<ReviewReplyView> listReviewReplies(@PathVariable UUID id) {
		return interactions.replies(id, viewer());
	}

	@PostMapping("/reviews/{id}/replies")
	@ResponseStatus(HttpStatus.CREATED)
	ReviewReplyView replyToReview(@PathVariable UUID id, @RequestBody ReviewReplyRequest request) {
		return interactions.reply(id, CurrentUser.id(), request.body());
	}

	@DeleteMapping("/review-replies/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteReviewReply(@PathVariable UUID id) {
		interactions.deleteReply(id, CurrentUser.id());
	}

	/** Crea (201) o edita (200) la reseña propia del item. */
	@PutMapping("/items/{id}/reviews/me")
	ResponseEntity<ReviewView> saveMyReview(@PathVariable UUID id, @RequestBody ReviewRequest request) {
		ReviewService.Saved saved = reviews.save(id, CurrentUser.id(), request);
		return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK).body(saved.view());
	}

	@DeleteMapping("/items/{id}/reviews/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteMyReview(@PathVariable UUID id) {
		reviews.deleteMine(id, CurrentUser.id());
	}

	@GetMapping("/users/{username}/reviews")
	PageResponse<ReviewView> getUserReviews(@PathVariable String username, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return reviews.userReviews(username, viewer(), page, size);
	}

	// --- Estadísticas y logros ---------------------------------------------------------------

	@GetMapping("/users/{username}/stats")
	UserStatsView getUserStats(@PathVariable String username) {
		UUID viewer = viewer();
		PublicUser owner = reviews.visibleUser(username, viewer);
		return stats.of(owner, owner.id().equals(viewer));
	}

	/** Logros: el propio usuario ve también los pendientes con su progreso. */
	@GetMapping("/users/{username}/achievements")
	AchievementsView getUserAchievements(@PathVariable String username) {
		UUID viewer = viewer();
		PublicUser owner = reviews.visibleUser(username, viewer);
		return achievements.of(owner, owner.id().equals(viewer));
	}

	// --- Administración ----------------------------------------------------------------------

	@GetMapping("/admin/achievements")
	@PreAuthorize("hasAuthority('achievement.manage')")
	List<AchievementAdminView> listAchievements() {
		return achievements.adminList();
	}

	@PostMapping("/admin/achievements")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('achievement.manage')")
	AchievementAdminView createAchievement(@RequestBody AchievementRequest request) {
		return achievements.create(request, CurrentUser.id());
	}

	@PutMapping("/admin/achievements/{id}")
	@PreAuthorize("hasAuthority('achievement.manage')")
	AchievementAdminView updateAchievement(@PathVariable UUID id, @RequestBody AchievementRequest request) {
		return achievements.update(id, request, CurrentUser.id());
	}

	/** Borra el logro (y lo quita a quien lo tenía). */
	@DeleteMapping("/admin/achievements/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('achievement.manage')")
	void deleteAchievement(@PathVariable UUID id) {
		achievements.delete(id);
	}

}
