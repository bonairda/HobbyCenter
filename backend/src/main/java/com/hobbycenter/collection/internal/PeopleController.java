package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Gente con tus gustos (ADR-193). */
@RestController
@RequestMapping("/api/v1")
class PeopleController {

	private final PeopleService people;

	PeopleController(PeopleService people) {
		this.people = people;
	}

	record AlikePersonView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame,
			@Schema(requiredMode = REQUIRED) int shared,
			@Schema(requiredMode = REQUIRED) List<CollectionItemRef> items) {
	}

	record CommonHobbyView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) int shared) {
	}

	record InCommonView(@Schema(requiredMode = REQUIRED) int shared,
			@Schema(requiredMode = REQUIRED) List<CommonHobbyView> hobbies,
			@Schema(requiredMode = REQUIRED) List<CollectionItemRef> items) {
	}

	record FriendWithItemView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame,
			@Schema(requiredMode = REQUIRED) boolean owns, @Schema(requiredMode = REQUIRED) boolean wants, String status,
			Integer rating) {
	}

	/** Personas que aún no sigo con más en común conmigo en un hobby. */
	@GetMapping("/me/people")
	List<AlikePersonView> listPeopleLikeMe(@RequestParam String hobby, @RequestParam(required = false) String section) {
		return people.alike(CurrentUser.id(), hobby, section)
			.stream()
			.map(a -> new AlikePersonView(a.user().username(), a.user().displayName(), avatar(a.user()),
					a.user().avatarFrame(), a.shared(),
					a.items()))
			.toList();
	}

	/** Lo que tengo en común con alguien. */
	@GetMapping("/users/{username}/in-common")
	InCommonView getInCommon(@PathVariable String username) {
		PeopleService.Common c = people.common(CurrentUser.id(), username);
		return new InCommonView(c.shared(),
				c.hobbies().stream().map(h -> new CommonHobbyView(h.slug(), h.shared())).toList(), c.items());
	}

	/** Amigos y personas que sigo que tienen, quieren o siguen este item. */
	@GetMapping("/items/{id}/friends")
	List<FriendWithItemView> listFriendsWithItem(@PathVariable UUID id) {
		return people.friendsWith(CurrentUser.id(), id)
			.stream()
			.map(f -> new FriendWithItemView(f.user().username(), f.user().displayName(), avatar(f.user()),
					f.user().avatarFrame(), f.owns(),
					f.wants(), f.status(), f.rating()))
			.toList();
	}

	private static String avatar(PublicUser u) {
		return u.avatarFileId() == null ? null : FileCatalog.thumbUrl(u.avatarFileId());
	}

}
