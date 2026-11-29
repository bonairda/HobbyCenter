package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.RoleAdminService;

import io.swagger.v3.oas.annotations.media.Schema;

/** Roles y permisos (ADR-089): consultarlos con admin.user.read; cambiarlos con admin.role.manage. */
@RestController
@RequestMapping("/api/v1/admin")
class AdminRolesController {

	private final RoleAdminService roles;

	AdminRolesController(RoleAdminService roles) {
		this.roles = roles;
	}

	record AdminRoleView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> name, @Schema(requiredMode = REQUIRED) boolean system,
			@Schema(requiredMode = REQUIRED) Set<String> permissions, @Schema(requiredMode = REQUIRED) long members) {

		static AdminRoleView of(RoleAdminService.RoleInfo r) {
			return new AdminRoleView(r.code(), r.name(), r.system(), r.permissions(), r.members());
		}

	}

	record PermissionView(@Schema(requiredMode = REQUIRED) String code, String description) {
	}

	record AdminRoleRequest(String code, Map<String, String> name, Set<String> permissions) {
	}

	@GetMapping("/roles/details")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<AdminRoleView> listRoleDetails() {
		return roles.roles().stream().map(AdminRoleView::of).toList();
	}

	@GetMapping("/permissions")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<PermissionView> listPermissions() {
		return roles.permissions().stream().map(p -> new PermissionView(p.code(), p.description())).toList();
	}

	@PostMapping("/roles")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('admin.role.manage')")
	AdminRoleView createRole(@RequestBody AdminRoleRequest r) {
		return AdminRoleView.of(roles.create(r.code(), r.name(), r.permissions()));
	}

	@PutMapping("/roles/{code}")
	@PreAuthorize("hasAuthority('admin.role.manage')")
	AdminRoleView updateRole(@PathVariable String code, @RequestBody AdminRoleRequest r) {
		return AdminRoleView.of(roles.update(code, r.name(), r.permissions()));
	}

	@DeleteMapping("/roles/{code}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('admin.role.manage')")
	void deleteRole(@PathVariable String code) {
		roles.delete(code);
	}

}
