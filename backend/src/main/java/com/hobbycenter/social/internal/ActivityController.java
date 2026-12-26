package com.hobbycenter.social.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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

import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.social.internal.SocialDtos.ActivityPage;
import com.hobbycenter.social.internal.SocialDtos.ActivityView;
import com.hobbycenter.social.internal.SocialDtos.CommentRequest;
import com.hobbycenter.social.internal.SocialDtos.CommentView;
import com.hobbycenter.social.internal.SocialDtos.ReactionRequest;

/** Feed, actividad de un usuario, comentarios y reacciones. Paginación por cursor. */
@RestController
@RequestMapping("/api/v1")
class ActivityController {

	private final ActivityService service;

	ActivityController(ActivityService service) {
		this.service = service;
	}

	@GetMapping("/me/feed")
	ActivityPage getMyFeed(@RequestParam(defaultValue = "ALL") ActivityService.Scope scope,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int size) {
		return service.feed(CurrentUser.id(), scope, hobby, cursor(cursor), size);
	}

	@GetMapping("/me/feed/hobbies")
	List<com.hobbycenter.shared.web.HobbyCount> countMyFeedByHobby(
			@RequestParam(defaultValue = "ALL") ActivityService.Scope scope) {
		return service.feedHobbies(CurrentUser.id(), scope);
	}

	@GetMapping("/users/{username}/activity")
	ActivityPage getUserActivity(@PathVariable String username, @RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int size) {
		return service.userActivity(username, viewer(), cursor(cursor), size);
	}

	@GetMapping("/activities/{id}")
	ActivityView getActivity(@PathVariable UUID id) {
		return service.activity(id, viewer());
	}

	/** @param zone zona horaria de quien mira, para saber cuándo empieza el día */
	@GetMapping("/activities/{id}/day")
	List<ActivityView> listActivityDay(@PathVariable UUID id, @RequestParam(defaultValue = "UTC") String zone) {
		try {
			return service.day(id, viewer(), java.time.ZoneId.of(zone));
		}
		catch (java.time.DateTimeException ex) {
			throw ApiException.badRequest("validation", "zone: unknown");
		}
	}

	@DeleteMapping("/activities/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteActivity(@PathVariable UUID id) {
		service.deleteActivity(id, CurrentUser.id());
	}

	@PutMapping("/activities/{id}/reactions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reactToActivity(@PathVariable UUID id, @RequestBody ReactionRequest r) {
		service.react(id, CurrentUser.id(), r.reaction());
	}

	@DeleteMapping("/activities/{id}/reactions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeActivityReaction(@PathVariable UUID id) {
		service.unreact(id, CurrentUser.id());
	}

	@GetMapping("/activities/{id}/comments")
	List<CommentView> listActivityComments(@PathVariable UUID id) {
		return service.comments(id, viewer());
	}

	@PostMapping("/activities/{id}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	CommentView commentActivity(@PathVariable UUID id, @RequestBody CommentRequest r) {
		return service.comment(id, CurrentUser.id(), r.body(), r.parentId());
	}

	@DeleteMapping("/activity-comments/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteActivityComment(@PathVariable UUID id) {
		service.deleteComment(id, CurrentUser.id());
	}

	private static UUID viewer() {
		return CurrentUser.idIfPresent().orElse(null);
	}

	private static UUID cursor(String cursor) {
		if (cursor == null || cursor.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(cursor);
		}
		catch (IllegalArgumentException ex) {
			throw ApiException.badRequest("validation", "cursor: invalid");
		}
	}

}
