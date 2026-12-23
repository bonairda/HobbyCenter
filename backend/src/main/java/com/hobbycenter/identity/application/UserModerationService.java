package com.hobbycenter.identity.application;

import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.UserModeration;
import com.hobbycenter.identity.domain.Role;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.UserStatusChanged;
import com.hobbycenter.shared.web.ApiException;

@Service
@Transactional
class UserModerationService implements UserModeration {

	private final UserRepository users;

	private final RefreshTokenService refreshTokens;

	private final ApplicationEventPublisher events;

	UserModerationService(UserRepository users, RefreshTokenService refreshTokens, ApplicationEventPublisher events) {
		this.users = users;
		this.refreshTokens = refreshTokens;
		this.events = events;
	}

	@Override
	public boolean suspend(UUID userId, UUID moderatorId) {
		if (userId.equals(moderatorId)) {
			throw ApiException.unprocessable("cannot-modify-self", "You cannot suspend yourself");
		}
		User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
		if (user.roleCodes().stream().anyMatch(Role.PRIVILEGED::contains)) {
			throw ApiException.forbidden("forbidden", "Administrators cannot be suspended from a report");
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			return false;
		}
		user.changeStatus(UserStatus.SUSPENDED);
		refreshTokens.revokeAll(userId);
		events.publishEvent(new UserStatusChanged(userId, UserStatus.ACTIVE.name(), UserStatus.SUSPENDED.name(), moderatorId,
				true));
		return true;
	}

}
