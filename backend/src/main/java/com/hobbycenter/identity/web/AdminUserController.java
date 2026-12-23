package com.hobbycenter.identity.web;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.AdminUserService;
import com.hobbycenter.identity.domain.Permission;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.web.IdentityDtos.AdminUpdateUserRequest;
import com.hobbycenter.identity.web.IdentityDtos.AdminUserView;
import com.hobbycenter.identity.web.IdentityDtos.RoleView;
import com.hobbycenter.shared.web.PageResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/admin")
class AdminUserController {

	private final AdminUserService admin;

	private final com.hobbycenter.identity.application.SecurityHistory history;

	AdminUserController(AdminUserService admin, com.hobbycenter.identity.application.SecurityHistory history) {
		this.history = history;
		this.admin = admin;
	}

	@GetMapping("/users")
	@PreAuthorize("hasAuthority('admin.user.read')")
	PageResponse<AdminUserView> searchUsers(@RequestParam(required = false) String q,
			@RequestParam(required = false) UserStatus status,
			@RequestParam(defaultValue = "false") boolean staffWithoutMfa, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
			@RequestParam(defaultValue = "createdAt,desc") String sort) {
		return PageResponse.of(admin.search(q, status, staffWithoutMfa, PageRequest.of(page, size, sortOf(sort))),
				AdminUserView::of);
	}

	/** {@code campo,asc|desc} con los campos que admite la tabla; si no, las más recientes primero. */
	private static Sort sortOf(String sort) {
		String[] parts = sort.split(",", 2);
		String field = switch (parts[0]) {
			case "username", "email", "createdAt", "lastLoginAt", "status" -> parts[0];
			default -> "createdAt";
		};
		Sort.Direction dir = parts.length > 1 && "asc".equalsIgnoreCase(parts[1]) ? Sort.Direction.ASC
				: Sort.Direction.DESC;
		return Sort.by(dir, field).and(Sort.by(Sort.Direction.DESC, "id"));
	}

	enum BulkUserAction {
		SUSPEND, REACTIVATE
	}

	record BulkUsersRequest(@jakarta.validation.constraints.NotNull List<UUID> ids,
			@jakarta.validation.constraints.NotNull BulkUserAction action) {
	}

	/** Suspender o reactivar varias cuentas a la vez, con las mismas reglas que una a una (ADR-088). */
	@org.springframework.web.bind.annotation.PostMapping("/users/bulk")
	@PreAuthorize("hasAuthority('admin.user.write')")
	List<com.hobbycenter.shared.web.Bulk.BulkOutcome> bulkUpdateUsers(
			@Valid @org.springframework.web.bind.annotation.RequestBody BulkUsersRequest r) {
		UserStatus target = r.action() == BulkUserAction.SUSPEND ? UserStatus.SUSPENDED : UserStatus.ACTIVE;
		return com.hobbycenter.shared.web.Bulk.run(r.ids(), id -> admin.update(id, target, null));
	}

	@GetMapping("/users/{id}")
	@PreAuthorize("hasAuthority('admin.user.read')")
	AdminUserView getUser(@PathVariable UUID id) {
		AdminUserView view = AdminUserView.of(admin.get(id));
		// Queda en el historial de seguridad de la persona (ADR-093)
		history.viewedByStaff(id, com.hobbycenter.shared.security.CurrentUser.id());
		return view;
	}

	@PatchMapping("/users/{id}")
	@PreAuthorize("hasAuthority('admin.user.write')")
	AdminUserView updateUser(@PathVariable UUID id, @Valid @RequestBody AdminUpdateUserRequest request) {
		return AdminUserView.of(admin.update(id, request.status(), request.roles()));
	}

	@GetMapping("/roles")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<RoleView> listRoles() {
		return admin.allRoles()
			.stream()
			.map(r -> new RoleView(r.getCode(),
					r.getPermissions().stream().map(Permission::getCode).collect(Collectors.toCollection(java.util.TreeSet::new))))
			.toList();
	}

}
