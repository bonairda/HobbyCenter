package com.hobbycenter.identity.domain;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

/** Rol RBAC. Catálogo fijo cargado por migración (V2). */
@Entity
@Table(name = "roles")
public class Role {

	public static final String USER = "USER";

	public static final String MODERATOR = "MODERATOR";

	public static final String ADMIN = "ADMIN";

	public static final String SUPER_ADMIN = "SUPER_ADMIN";

	/** Roles que solo puede asignar quien tenga {@code admin.role.manage}. */
	public static final Set<String> PRIVILEGED = Set.of(ADMIN, SUPER_ADMIN);

	@Id
	private UUID id;

	private String code;

	@ManyToMany(fetch = FetchType.EAGER)
	@JoinTable(name = "role_permissions", joinColumns = @JoinColumn(name = "role_id"),
			inverseJoinColumns = @JoinColumn(name = "permission_id"))
	private Set<Permission> permissions = new HashSet<>();

	protected Role() {
	}

	public UUID getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public Set<Permission> getPermissions() {
		return permissions;
	}

}
