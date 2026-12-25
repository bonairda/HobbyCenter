package com.hobbycenter.identity.web;

import java.time.Duration;

import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.web.ApiException;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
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

import com.hobbycenter.identity.application.SocialService;
import com.hobbycenter.identity.application.SocialService.UserSummary;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/** Grafo social: seguir, amistades y bloqueos (ADR-044). Los usuarios se indican por username. */
@RestController
@RequestMapping("/api/v1")
class SocialController {

	private final SocialService social;

	private final RateLimiter limiter;

	SocialController(SocialService social, RateLimiter limiter) {
		this.social = social;
		this.limiter = limiter;
	}

	record UserSummaryView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame) {

		static UserSummaryView of(UserSummary u) {
			return new UserSummaryView(u.username(), u.displayName(),
					u.avatarFileId() == null ? null : com.hobbycenter.files.FileCatalog.thumbUrl(u.avatarFileId()),
					u.avatarFrame());
		}

	}

	record FriendView(@Schema(requiredMode = REQUIRED) UserSummaryView user,
			@Schema(requiredMode = REQUIRED) Instant since) {
	}

	record FriendRequestView(@Schema(requiredMode = REQUIRED) UUID id,
			@Schema(requiredMode = REQUIRED) UserSummaryView user, @Schema(requiredMode = REQUIRED) Instant createdAt) {

		static FriendRequestView of(SocialService.FriendRequest r) {
			return new FriendRequestView(r.id(), UserSummaryView.of(r.user()), r.createdAt());
		}

	}

	record FriendRequestsView(@Schema(requiredMode = REQUIRED) List<FriendRequestView> incoming,
			@Schema(requiredMode = REQUIRED) List<FriendRequestView> outgoing) {
	}

	record FriendRequestCreate(@NotBlank String username) {
	}

	// --- Seguir ------------------------------------------------------------------------

	@PutMapping("/me/following/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void followUser(@PathVariable String username) {
		social.follow(CurrentUser.id(), username);
	}

	@DeleteMapping("/me/following/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unfollowUser(@PathVariable String username) {
		social.unfollow(CurrentUser.id(), username);
	}

	@GetMapping("/users/{username}/followers")
	PageResponse<UserSummaryView> listFollowers(@PathVariable String username,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "30") int size) {
		return map(social.followList(username, CurrentUser.idIfPresent().orElse(null), true, page, size));
	}

	@GetMapping("/users/{username}/following")
	PageResponse<UserSummaryView> listFollowing(@PathVariable String username,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "30") int size) {
		return map(social.followList(username, CurrentUser.idIfPresent().orElse(null), false, page, size));
	}

	// --- Encontrar personas (ADR-073) ---------------------------------------------------

	/**
	 * @param mutualFriends amigos en común
	 */
	record PersonView(@Schema(requiredMode = REQUIRED) UserSummaryView user,
			@Schema(requiredMode = REQUIRED) boolean following, @Schema(requiredMode = REQUIRED) boolean friend,
			@Schema(requiredMode = REQUIRED) boolean requested, @Schema(requiredMode = REQUIRED) int mutualFriends) {

		static PersonView of(SocialService.Person p) {
			return new PersonView(UserSummaryView.of(p.user()), p.following(), p.friend(), p.requested(),
					p.mutualFriends());
		}

	}

	/** Buscar personas por usuario o nombre (mín. 2 caracteres; 60 búsquedas por minuto). */
	@GetMapping("/people")
	List<PersonView> searchPeople(@RequestParam String q) {
		UUID me = CurrentUser.id();
		if (!limiter.tryAcquire("people-search|" + me, 60, Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many searches, try again later");
		}
		return social.searchPeople(me, q, 20).stream().map(PersonView::of).toList();
	}

	@GetMapping("/me/people/suggestions")
	List<PersonView> listPeopleSuggestions() {
		return social.suggestions(CurrentUser.id(), 8).stream().map(PersonView::of).toList();
	}

	// --- Amistad --------------------------------------------------------------------------

	@GetMapping("/me/friends")
	List<FriendView> listMyFriends() {
		return social.friends(CurrentUser.id())
			.stream()
			.map(f -> new FriendView(UserSummaryView.of(f.user()), f.since()))
			.toList();
	}

	@GetMapping("/me/friends/requests")
	FriendRequestsView listFriendRequests() {
		SocialService.FriendRequests r = social.requests(CurrentUser.id());
		return new FriendRequestsView(r.incoming().stream().map(FriendRequestView::of).toList(),
				r.outgoing().stream().map(FriendRequestView::of).toList());
	}

	@PostMapping("/me/friends/requests")
	@ResponseStatus(HttpStatus.CREATED)
	FriendRequestView sendFriendRequest(@Valid @RequestBody FriendRequestCreate request) {
		return FriendRequestView.of(social.sendRequest(CurrentUser.id(), request.username()));
	}

	@PostMapping("/me/friends/requests/{id}/accept")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void acceptFriendRequest(@PathVariable UUID id) {
		social.accept(CurrentUser.id(), id);
	}

	@PostMapping("/me/friends/requests/{id}/decline")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void declineFriendRequest(@PathVariable UUID id) {
		social.decline(CurrentUser.id(), id);
	}

	@DeleteMapping("/me/friends/requests/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void cancelFriendRequest(@PathVariable UUID id) {
		social.cancel(CurrentUser.id(), id);
	}

	@DeleteMapping("/me/friends/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeFriend(@PathVariable String username) {
		social.unfriend(CurrentUser.id(), username);
	}

	// --- Bloqueos ---------------------------------------------------------------------------

	@GetMapping("/me/blocks")
	List<UserSummaryView> listMyBlocks() {
		return social.blocks(CurrentUser.id()).stream().map(UserSummaryView::of).toList();
	}

	@PutMapping("/me/blocks/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void blockUser(@PathVariable String username) {
		social.block(CurrentUser.id(), username);
	}

	@DeleteMapping("/me/blocks/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unblockUser(@PathVariable String username) {
		social.unblock(CurrentUser.id(), username);
	}

	private static PageResponse<UserSummaryView> map(PageResponse<UserSummary> page) {
		return new PageResponse<>(page.content().stream().map(UserSummaryView::of).toList(), page.page(), page.size(),
				page.totalElements(), page.totalPages());
	}

}
