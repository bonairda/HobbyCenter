package com.hobbycenter.configuration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import com.hobbycenter.configuration.MenuCatalog.MenuItemDef;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "menu_items")
@EntityListeners(AuditingEntityListener.class)
class MenuItem {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID parentId;

	private String scope;

	private String audience = "ALL";

	private UUID hobbyId;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> labelI18n = new HashMap<>();

	private String icon;

	private String route;

	private String requiredModule;

	/** Solo lo ponen las migraciones: con {@link #requiredModule}, vale cualquiera de los dos. */
	private String alternativeModule;

	private String requiredPermission;

	private String requiredFeature;

	private int sortOrder;

	private boolean visible = true;

	@CreatedDate
	private Instant createdAt;

	@LastModifiedDate
	private Instant updatedAt;

	@CreatedBy
	private UUID createdBy;

	@LastModifiedBy
	private UUID updatedBy;

	protected MenuItem() {
	}

	MenuItem(String scope) {
		this.scope = scope;
	}

	record Data(UUID parentId, String scope, String audience, UUID hobbyId, Map<String, String> label, String icon,
			String route, String requiredModule, String requiredPermission, String requiredFeature, int sortOrder,
			boolean visible) {
	}

	void update(Data d) {
		this.parentId = d.parentId();
		this.scope = d.scope();
		this.audience = d.audience();
		this.hobbyId = d.hobbyId();
		this.labelI18n = d.label();
		this.icon = d.icon();
		this.route = d.route();
		this.requiredModule = d.requiredModule();
		this.requiredPermission = d.requiredPermission();
		this.requiredFeature = d.requiredFeature();
		this.sortOrder = d.sortOrder();
		this.visible = d.visible();
	}

	void reorder(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	MenuItemDef toDef() {
		return new MenuItemDef(id, parentId, scope, audience, hobbyId, labelI18n, icon, route, requiredModule,
				alternativeModule, requiredPermission, requiredFeature, sortOrder);
	}

	UUID getId() {
		return id;
	}

	UUID getParentId() {
		return parentId;
	}

	String getScope() {
		return scope;
	}

	String getAudience() {
		return audience;
	}

	UUID getHobbyId() {
		return hobbyId;
	}

	Map<String, String> getLabelI18n() {
		return labelI18n;
	}

	String getIcon() {
		return icon;
	}

	String getRoute() {
		return route;
	}

	String getRequiredModule() {
		return requiredModule;
	}

	String getRequiredPermission() {
		return requiredPermission;
	}

	String getRequiredFeature() {
		return requiredFeature;
	}

	int getSortOrder() {
		return sortOrder;
	}

	boolean isVisible() {
		return visible;
	}

}
