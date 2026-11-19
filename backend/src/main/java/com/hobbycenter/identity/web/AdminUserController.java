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

	AdminUserController(AdminUserService admin) {
		this.admin = admin;
	}

	@GetMapping("/users")
	@PreAuthorize("hasAuthority('admin.user.read')")
	PageResponse<AdminUserView> searchUsers(@RequestParam(required = false) String q,
			@RequestParam(required = false) UserStatus status, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return PageResponse.of(
				admin.search(q, status, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
				AdminUserView::of);
	}

	@GetMapping("/users/{id}")
	@PreAuthorize("hasAuthority('admin.user.read')")
	AdminUserView getUser(@PathVariable UUID id) {
		return AdminUserView.of(admin.get(id));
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
