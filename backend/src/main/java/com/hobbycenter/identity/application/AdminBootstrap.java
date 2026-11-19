package com.hobbycenter.identity.application;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.domain.Role;
import com.hobbycenter.identity.domain.RoleRepository;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserStatus;

/**
 * Primer administrador: los emails de {@code hobbycenter.identity.bootstrap-admin-emails}
 * reciben SUPER_ADMIN al verificar su cuenta (o al arrancar, si ya estaba verificada).
 */
@Component
class AdminBootstrap {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

	private final IdentityProperties props;

	private final UserRepository users;

	private final RoleRepository roles;

	AdminBootstrap(IdentityProperties props, UserRepository users, RoleRepository roles) {
		this.props = props;
		this.users = users;
		this.roles = roles;
	}

	void applyTo(User user) {
		boolean listed = props.bootstrapAdminEmails()
			.stream()
			.map(User::normalizeEmail)
			.anyMatch(e -> e.equals(user.getEmail()));
		if (listed && user.getStatus() == UserStatus.ACTIVE && !user.hasRole(Role.SUPER_ADMIN)) {
			user.getRoles().add(roles.findByCode(Role.SUPER_ADMIN).orElseThrow());
			log.info("Granted SUPER_ADMIN to bootstrap admin {}", user.getId());
		}
	}

	@EventListener(ApplicationReadyEvent.class)
	@Transactional
	public void onStartup() {
		List<String> emails = props.bootstrapAdminEmails().stream().map(User::normalizeEmail).toList();
		if (!emails.isEmpty()) {
			users.findActiveByEmails(emails).forEach(this::applyTo);
		}
	}

}
