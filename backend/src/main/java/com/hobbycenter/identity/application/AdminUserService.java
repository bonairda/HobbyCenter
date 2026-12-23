package com.hobbycenter.identity.application;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.domain.Role;
import com.hobbycenter.identity.domain.RoleRepository;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.UserRolesChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserStatusChanged;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/** Gestión de usuarios desde administración. */
@Service
public class AdminUserService {

	public static final String ROLE_MANAGE = "admin.role.manage";

	private final UserRepository users;

	private final RoleRepository roles;

	private final RefreshTokenService refreshTokens;

	private final ApplicationEventPublisher events;

	private final StaffWithoutMfa staffWithoutMfa;

	AdminUserService(UserRepository users, RoleRepository roles, RefreshTokenService refreshTokens,
			ApplicationEventPublisher events, StaffWithoutMfa staffWithoutMfa) {
		this.staffWithoutMfa = staffWithoutMfa;
		this.users = users;
		this.roles = roles;
		this.refreshTokens = refreshTokens;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public Page<User> search(String q, UserStatus status, boolean onlyStaffWithoutMfa, Pageable pageable) {
		// Filtros opcionales sin parámetros nulos en SQL (PostgreSQL no puede tipar un null suelto).
		Specification<User> spec = (root, cq, cb) -> cb.conjunction();
		if (q != null && !q.isBlank()) {
			String like = "%" + q.trim().toLowerCase(java.util.Locale.ROOT) + "%";
			spec = spec.and((root, cq, cb) -> cb.or(cb.like(cb.lower(root.get("email")), like),
					cb.like(cb.lower(root.get("username")), like)));
		}
		if (status != null) {
			spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
		}
		if (onlyStaffWithoutMfa) {
			List<UUID> ids = staffWithoutMfa.ids();
			spec = spec.and((root, cq, cb) -> ids.isEmpty() ? cb.disjunction() : root.get("id").in(ids));
		}
		return users.findAll(spec, pageable);
	}

	@Transactional(readOnly = true)
	public User get(UUID id) {
		return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
	}

	public List<Role> allRoles() {
		return roles.findAll();
	}

	/**
	 * Cambia estado y/o roles. Reglas: nadie se modifica a sí mismo; tocar ADMIN o
	 * SUPER_ADMIN (o a un usuario que los tenga) exige {@code admin.role.manage};
	 * USER siempre se conserva; DELETED solo lo pone el propio usuario.
	 */
	@Transactional
	public User update(UUID id, UserStatus newStatus, Set<String> newRoles) {
		UUID actor = CurrentUser.id();
		if (actor.equals(id)) {
			throw ApiException.unprocessable("cannot-modify-self", "You cannot change your own account here");
		}
		User user = get(id);
		boolean canManagePrivileged = CurrentUser.hasAuthority(ROLE_MANAGE);
		boolean targetPrivileged = user.roleCodes().stream().anyMatch(Role.PRIVILEGED::contains);
		if (targetPrivileged && !canManagePrivileged) {
			throw ApiException.forbidden("forbidden", "Only super admins can modify administrators");
		}

		if (newStatus != null && newStatus != user.getStatus()) {
			if (newStatus == UserStatus.DELETED || user.getStatus() == UserStatus.DELETED) {
				throw ApiException.unprocessable("invalid-status", "Deleted accounts are managed by their owner");
			}
			String old = user.getStatus().name();
			user.changeStatus(newStatus);
			if (newStatus == UserStatus.SUSPENDED) {
				refreshTokens.revokeAll(id);
			}
			events.publishEvent(new UserStatusChanged(id, old, newStatus.name(), actor, false));
		}

		if (newRoles != null) {
			Set<String> wanted = new HashSet<>(newRoles);
			wanted.add(Role.USER);
			Set<String> old = user.roleCodes();
			Set<String> changed = new HashSet<>(wanted);
			changed.addAll(old);
			changed.removeIf(r -> wanted.contains(r) && old.contains(r));
			if (changed.stream().anyMatch(Role.PRIVILEGED::contains) && !canManagePrivileged) {
				throw ApiException.forbidden("forbidden", "Only super admins can assign administrator roles");
			}
			List<Role> resolved = roles.findByCodeIn(wanted);
			if (resolved.size() != wanted.size()) {
				throw ApiException.badRequest("unknown-role", "Unknown role in " + wanted);
			}
			// Un rol con permisos que quien asigna no tiene es también privilegiado (ADR-089)
			if (!canManagePrivileged) {
				for (Role r : roles.findByCodeIn(changed)) {
					boolean escalates = r.getPermissions()
						.stream()
						.anyMatch(p -> !CurrentUser.hasAuthority(p.getCode()));
					if (escalates) {
						throw ApiException.forbidden("forbidden",
								"You cannot assign a role with permissions you do not have: " + r.getCode());
					}
				}
			}
			if (!changed.isEmpty()) {
				user.getRoles().clear();
				user.getRoles().addAll(resolved);
				java.util.Map<String, java.util.Map<String, String>> names = new java.util.HashMap<>();
				roles.findByCodeIn(changed)
					.forEach(r -> names.put(r.getCode(), r.getNameI18n() == null ? java.util.Map.of() : r.getNameI18n()));
				events.publishEvent(new UserRolesChanged(id, old, user.roleCodes(), actor, names));
			}
		}
		return user;
	}

}
