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

	private final GoalService goals;

	private final YearReviewService yearReviews;

	private final PartRatingService partRatings;

	EngagementController(ReviewService reviews, AchievementService achievements, StatsService stats,
			ReviewInteractions interactions, GoalService goals, YearReviewService yearReviews,
			PartRatingService partRatings) {
		this.partRatings = partRatings;
		this.yearReviews = yearReviews;
		this.goals = goals;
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
			@Parameter(description = "recent (por defecto) o helpful (más votadas como útiles)") @RequestParam(required = false) String sort,
			@Parameter(description = "Solo las de esas estrellas, de 1 a 5 (las medias cuentan en la de arriba)") @RequestParam(required = false) Integer stars) {
		return reviews.itemReviews(id, viewer(), page, size, sort, stars);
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

	// --- Votos por episodio (ADR-121) ------------------------------------------------------------

	/** Episodios o capítulos con su nota media y mi voto; sin {@code page}, la página de {@code upTo}. */
	@GetMapping("/items/{id}/parts")
	EngagementDtos.ItemPartsView getItemParts(@PathVariable UUID id, @RequestParam(required = false) Integer page,
			@RequestParam(defaultValue = "50") int size,
			@Parameter(description = "Por dónde va quien mira: hasta ahí se enseña si no se sabe cuántos hay") @RequestParam(defaultValue = "0") int upTo) {
		return partRatings.parts(id, viewer(), page, size, upTo);
	}

	@PutMapping("/items/{id}/parts/{number}/rating")
	EngagementDtos.ItemPartView rateItemPart(@PathVariable UUID id, @PathVariable int number,
			@RequestBody EngagementDtos.PartRatingRequest request) {
		return partRatings.rate(id, CurrentUser.id(), number, request.rating());
	}

	@DeleteMapping("/items/{id}/parts/{number}/rating")
	EngagementDtos.ItemPartView unrateItemPart(@PathVariable UUID id, @PathVariable int number) {
		return partRatings.unrate(id, CurrentUser.id(), number);
	}

	@GetMapping("/users/{username}/reviews")
	PageResponse<ReviewView> getUserReviews(@PathVariable String username, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return reviews.userReviews(username, viewer(), page, size);
	}

	// --- Estadísticas y logros ---------------------------------------------------------------

	@GetMapping("/users/{username}/stats")
	UserStatsView getUserStats(@PathVariable String username, @RequestParam(required = false) String hobby) {
		UUID viewer = viewer();
		PublicUser owner = reviews.visibleUser(username, viewer);
		return stats.of(owner, hobby, owner.id().equals(viewer));
	}

	/** Logros: el propio usuario ve también los pendientes con su progreso. */
	@GetMapping("/users/{username}/achievements")
	AchievementsView getUserAchievements(@PathVariable String username) {
		UUID viewer = viewer();
		PublicUser owner = reviews.visibleUser(username, viewer);
		return achievements.of(owner, owner.id().equals(viewer));
	}

	// --- Retos anuales (ADR-102) ---------------------------------------------------------------

	/**
	 * @param metric FINISHED (acabar), COMPLETED (completar del todo), ADDED (añadir a la colección), SESSIONS y
	 * HOURS (anotar en el diario) o CUSTOM (propio, contado a mano)
	 * @param label el reto con todas sus palabras; null en los genéricos
	 * @param hobby slug; null = todos los hobbies
	 */
	record GoalView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) UUID id,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int year,
			String hobby, String hobbyName, String label,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String metric,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int target,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long progress,
			java.time.Instant reachedAt) {
	}

	record GoalsView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int year,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<GoalView> goals) {
	}

	/**
	 * @param year por defecto, el actual
	 * @param kind uno de los que ofrece el hobby ({@code /goal-kinds})
	 * @param title nombre de uno propio (CUSTOM)
	 */
	record GoalRequest(Integer year, String hobby,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) GoalService.GoalMetric metric,
			String kind, String title,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int target) {
	}

	record GoalTargetRequest(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int target) {
	}

	record GoalCountRequest(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int done) {
	}

	/** Un reto de los que ofrece un hobby (ADR-316). */
	record GoalKindView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String code,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) GoalService.GoalMetric metric,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String name) {
	}

	@GetMapping("/goal-kinds")
	List<GoalKindView> listGoalKinds(@org.springframework.web.bind.annotation.RequestParam String hobby) {
		return goals.kinds(hobby)
			.stream()
			.map(k -> new GoalKindView(k.code(), k.metric(), com.hobbycenter.shared.i18n.I18n.resolve(k.name())))
			.toList();
	}

	@GetMapping("/me/goals")
	GoalsView listMyGoals(@org.springframework.web.bind.annotation.RequestParam(required = false) Integer year) {
		int y = year == null ? goals.currentYear() : year;
		return new GoalsView(y, goals.list(CurrentUser.id(), y).stream().map(EngagementController::goalView).toList());
	}

	@PostMapping("/me/goals")
	@org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
	GoalView createGoal(@RequestBody GoalRequest r) {
		return goalView(goals.create(CurrentUser.id(), r.year(), r.hobby(), r.metric(), r.kind(), r.title(), r.target()));
	}

	@PutMapping("/me/goals/{id}")
	GoalView updateGoal(@PathVariable UUID id, @RequestBody GoalTargetRequest r) {
		return goalView(goals.update(CurrentUser.id(), id, r.target()));
	}

	/** Por dónde va un reto propio. */
	@PutMapping("/me/goals/{id}/count")
	GoalView countGoal(@PathVariable UUID id, @RequestBody GoalCountRequest r) {
		return goalView(goals.count(CurrentUser.id(), id, r.done()));
	}

	@DeleteMapping("/me/goals/{id}")
	@org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
	void deleteGoal(@PathVariable UUID id) {
		goals.delete(CurrentUser.id(), id);
	}

	/** Retos de otra persona (con la misma privacidad que sus estadísticas). */
	@GetMapping("/users/{username}/goals")
	GoalsView getUserGoals(@PathVariable String username,
			@org.springframework.web.bind.annotation.RequestParam(required = false) Integer year) {
		PublicUser owner = reviews.visibleUser(username, viewer());
		int y = year == null ? goals.currentYear() : year;
		return new GoalsView(y, goals.list(owner.id(), y).stream().map(EngagementController::goalView).toList());
	}

	private static GoalView goalView(GoalService.GoalProgress p) {
		GoalService.Goal g = p.goal();
		return new GoalView(g.id(), g.year(), p.hobby(), p.hobbyName() == null ? null : com.hobbycenter.shared.i18n.I18n.resolve(p.hobbyName()),
				p.label() == null ? null : com.hobbycenter.shared.i18n.I18n.resolve(p.label()),
				g.metric().name(), g.target(), p.progress(), g.reachedAt());
	}

	// --- Tu año (ADR-103) ----------------------------------------------------------------------

	record YearHobbyView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String slug, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String name, String icon, String color, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long added,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long completed, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long sessions, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long minutes) {
	}

	record YearItemView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) UUID id, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String title, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String hobby, String coverUrl, Integer rating,
			Long sessions) {
	}

	record YearBadgeView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String code, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String name, String icon) {
	}

	/**
	 * Resumen público de un año de una persona.
	 * @param collectionShown false si no muestra su colección (entonces hobbies, terminados y lo más
	 * anotado van vacíos)
	 */
	record YearReviewView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String username, String displayName, String avatarUrl, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int year,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) boolean collectionShown, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<YearHobbyView> hobbies, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long added, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long completed,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long sessions, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long minutes, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<YearItemView> finished, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<YearItemView> mostLogged,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long reviews, Double reviewAverage, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<YearItemView> favorites,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<YearBadgeView> achievements, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int goalsReached, @io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int goals,
			@io.swagger.v3.oas.annotations.media.Schema(description = "Entradas privadas del diario que no se cuentan; solo lo ve su dueño") Long privateSessions) {
	}

	/** «Tu año en HobbyCenter»: lo añadido, terminado, jugado y valorado ese año (sin datos privados). */
	@GetMapping("/users/{username}/year/{year}")
	YearReviewView getUserYearReview(@PathVariable String username, @PathVariable int year,
			@RequestParam(required = false) String hobby) {
		if (year < 2000 || year > goals.currentYear()) {
			throw com.hobbycenter.shared.web.ApiException.notFound("Year");
		}
		PublicUser owner = reviews.visibleUser(username, viewer());
		UUID hobbyId = stats.hobbyId(hobby);
		YearReviewService.Review r = yearReviews.of(owner, hobbyId, year, owner.id().equals(viewer()));
		var c = r.collection();
		List<YearHobbyView> hobbies = c == null ? List.of()
				: c.hobbies().stream().map(h -> new YearHobbyView(h.slug(), com.hobbycenter.shared.i18n.I18n.resolve(h.name()),
						h.icon(), h.color(), h.added(), h.completed(), h.sessions(), h.minutes())).toList();
		// La lista, de todos para poder elegir; las cifras, del elegido (ADR-297)
		List<YearHobbyView> counted = hobbyId == null ? hobbies
				: hobbies.stream().filter(h -> h.slug().equals(hobby)).toList();
		return new YearReviewView(owner.username(), owner.displayName(),
				owner.avatarFileId() == null ? null : com.hobbycenter.files.FileCatalog.thumbUrl(owner.avatarFileId()), year,
				c != null, hobbies, counted.stream().mapToLong(YearHobbyView::added).sum(),
				counted.stream().mapToLong(YearHobbyView::completed).sum(),
				counted.stream().mapToLong(YearHobbyView::sessions).sum(),
				counted.stream().mapToLong(YearHobbyView::minutes).sum(),
				c == null ? List.of() : c.finished().stream()
					.map(e -> new YearItemView(e.itemId(), e.title(), e.hobby(), e.coverUrl(), null, null)).toList(),
				c == null ? List.of() : c.mostLogged().stream()
					.map(t -> new YearItemView(t.item().itemId(), t.item().title(), t.item().hobby(), t.item().coverUrl(),
							null, t.sessions())).toList(),
				r.reviews(), r.reviewAverage(),
				r.favorites().stream().map(f -> new YearItemView(f.itemId(), f.title(), f.hobby(), f.coverUrl(), f.rating(),
						null)).toList(),
				r.achievements().stream().map(b -> new YearBadgeView(b.code(), b.name(), b.icon())).toList(),
				r.goalsReached(), r.goals(), r.privateSessions());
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
