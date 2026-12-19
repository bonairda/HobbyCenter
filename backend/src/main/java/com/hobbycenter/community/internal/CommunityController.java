package com.hobbycenter.community.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.community.internal.CommunityDtos.CommunityMemberView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityMembershipView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityRequest;
import com.hobbycenter.community.internal.CommunityDtos.CommunitySearchHitView;
import com.hobbycenter.community.internal.CommunityDtos.ForumOrderRequest;
import com.hobbycenter.community.internal.CommunityDtos.CommunitySummaryView;
import com.hobbycenter.community.internal.CommunityDtos.CommunityView;
import com.hobbycenter.community.internal.CommunityDtos.CreatedTopicView;
import com.hobbycenter.community.internal.CommunityDtos.ForumPageView;
import com.hobbycenter.community.internal.CommunityDtos.ForumRequest;
import com.hobbycenter.community.internal.CommunityDtos.ForumView;
import com.hobbycenter.community.internal.CommunityDtos.MemberUpdateRequest;
import com.hobbycenter.community.internal.CommunityDtos.PostRequest;
import com.hobbycenter.community.internal.CommunityDtos.TopicRequest;
import com.hobbycenter.community.internal.CommunityDtos.TopicUpdateRequest;
import com.hobbycenter.community.internal.CommunityDtos.RecentTopicView;
import com.hobbycenter.community.internal.CommunityDtos.TopicView;
import com.hobbycenter.community.internal.CommunityDtos.SolutionRequest;
import com.hobbycenter.community.internal.CommunityDtos.SolutionView;
import com.hobbycenter.community.internal.CommunityDtos.VoteRequest;
import com.hobbycenter.community.internal.CommunityDtos.VoteView;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

/** Comunidades, membresía, foros, topics y posts (ADR-047). */
@RestController
@RequestMapping("/api/v1")
class CommunityController {

	private final CommunityService service;

	private final CommunitySearch search;

	CommunityController(CommunityService service, CommunitySearch search) {
		this.search = search;
		this.service = service;
	}

	private static UUID viewer() {
		return CurrentUser.idIfPresent().orElse(null);
	}

	// --- Comunidades ---------------------------------------------------------------------------

	@GetMapping("/communities")
	PageResponse<CommunitySummaryView> searchCommunities(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return service.search(hobby, section, q, page, size);
	}

	@GetMapping("/me/communities")
	List<CommunitySummaryView> listMyCommunities() {
		return service.mine(CurrentUser.id());
	}

	@PostMapping("/communities")
	@ResponseStatus(HttpStatus.CREATED)
	CommunityView createCommunity(@RequestBody CommunityRequest r) {
		return service.create(CurrentUser.id(), r);
	}

	@GetMapping("/communities/{slug}")
	CommunityView getCommunity(@PathVariable String slug) {
		return service.view(slug, viewer());
	}

	@PatchMapping("/communities/{slug}")
	CommunityView updateCommunity(@PathVariable String slug, @RequestBody CommunityRequest r,
			@RequestHeader(name = "If-Match", required = false) Integer ifMatch) {
		return service.update(slug, CurrentUser.id(), r, ifMatch);
	}

	@DeleteMapping("/communities/{slug}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteCommunity(@PathVariable String slug) {
		service.delete(slug, CurrentUser.id());
	}

	// --- Membresía -------------------------------------------------------------------------

	@PostMapping("/communities/{slug}/membership")
	CommunityMembershipView joinCommunity(@PathVariable String slug) {
		return service.join(slug, CurrentUser.id());
	}

	@DeleteMapping("/communities/{slug}/membership")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void leaveCommunity(@PathVariable String slug) {
		service.leave(slug, CurrentUser.id());
	}

	@GetMapping("/communities/{slug}/members")
	List<CommunityMemberView> listCommunityMembers(@PathVariable String slug,
			@RequestParam(required = false) String status) {
		return service.members(slug, viewer(), status);
	}

	@PutMapping("/communities/{slug}/members/{username}")
	CommunityMemberView updateCommunityMember(@PathVariable String slug, @PathVariable String username,
			@RequestBody MemberUpdateRequest r) {
		return service.updateMember(slug, username, CurrentUser.id(), r);
	}

	@DeleteMapping("/communities/{slug}/members/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeCommunityMember(@PathVariable String slug, @PathVariable String username) {
		service.removeMember(slug, username, CurrentUser.id());
	}

	// --- Foros -------------------------------------------------------------------------------

	@PostMapping("/communities/{slug}/forums")
	@ResponseStatus(HttpStatus.CREATED)
	ForumView createForum(@PathVariable String slug, @RequestBody ForumRequest r) {
		return service.createForum(slug, CurrentUser.id(), r);
	}

	@PutMapping("/communities/{slug}/forums/order")
	List<ForumView> reorderForums(@PathVariable String slug, @RequestBody ForumOrderRequest r) {
		return service.reorderForums(slug, CurrentUser.id(), r.forumIds());
	}

	@GetMapping("/communities/{slug}/search")
	List<CommunitySearchHitView> searchCommunityPosts(@PathVariable String slug, @RequestParam String q) {
		return search.searchPosts(slug, viewer(), q);
	}

	@PatchMapping("/forums/{id}")
	ForumView updateForum(@PathVariable UUID id, @RequestBody ForumRequest r) {
		return service.updateForum(id, CurrentUser.id(), r);
	}

	@DeleteMapping("/forums/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteForum(@PathVariable UUID id) {
		service.deleteForum(id, CurrentUser.id());
	}

	@GetMapping("/forums/{id}/topics")
	/** @param sort ACTIVE (por defecto), TOP, NEW o UNANSWERED */
	ForumPageView getForumTopics(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(defaultValue = "ACTIVE") String sort) {
		return service.forumPage(id, viewer(), page, size, sort);
	}

	// --- Topics y posts ---------------------------------------------------------------------

	@PostMapping("/forums/{id}/topics")
	@ResponseStatus(HttpStatus.CREATED)
	CreatedTopicView createTopic(@PathVariable UUID id, @RequestBody TopicRequest r) {
		return new CreatedTopicView(service.createTopic(id, CurrentUser.id(), r.title(), r.body()));
	}

	/** @param page sin indicar, la última página (respuestas más recientes) */
	/** Temas con actividad reciente en las comunidades que puedes leer (ADR-176). */
	@GetMapping("/topics/recent")
	List<RecentTopicView> listRecentTopics(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(required = false) String community,
			@RequestParam(defaultValue = "8") int limit) {
		return service.recentTopics(viewer(), hobby, section, community, limit);
	}

	@GetMapping("/topics/{id}")
	TopicView getTopic(@PathVariable UUID id, @RequestParam(required = false) Integer page) {
		return service.topicPage(id, viewer(), page);
	}

	@PatchMapping("/topics/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void updateTopic(@PathVariable UUID id, @RequestBody TopicUpdateRequest r) {
		service.updateTopic(id, CurrentUser.id(), r);
	}

	@DeleteMapping("/topics/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteTopic(@PathVariable UUID id) {
		service.deleteTopic(id, CurrentUser.id());
	}

	@PostMapping("/topics/{id}/posts")
	@ResponseStatus(HttpStatus.CREATED)
	CreatedTopicView replyToTopic(@PathVariable UUID id, @RequestBody PostRequest r) {
		return new CreatedTopicView(service.reply(id, CurrentUser.id(), r.body(), r.replyToId()));
	}

	@PatchMapping("/posts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void editPost(@PathVariable UUID id, @RequestBody PostRequest r) {
		service.editPost(id, CurrentUser.id(), r.body());
	}

	@PutMapping("/posts/{id}/vote")
	VoteView votePost(@PathVariable UUID id, @RequestBody VoteRequest r) {
		return service.vote(id, CurrentUser.id(), r.value());
	}

	@PutMapping("/topics/{id}/solution")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void setTopicSolution(@PathVariable UUID id, @RequestBody SolutionRequest r) {
		service.setSolution(id, CurrentUser.id(), r.postId());
	}

	@DeleteMapping("/posts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deletePost(@PathVariable UUID id) {
		service.deletePost(id, CurrentUser.id());
	}

}
