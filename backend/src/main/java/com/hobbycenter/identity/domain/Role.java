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

	/** Nombre en cada idioma ({@code es}, {@code en}); lo cambia {@code RoleAdminService}. */
	@org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
	@jakarta.persistence.Column(name = "name_i18n", insertable = false, updatable = false)
	private java.util.Map<String, String> nameI18n;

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

	public java.util.Map<String, String> getNameI18n() {
		return nameI18n;
	}

	public Set<Permission> getPermissions() {
		return permissions;
	}

}
