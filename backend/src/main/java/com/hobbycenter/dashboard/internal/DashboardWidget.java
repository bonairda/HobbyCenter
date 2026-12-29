package com.hobbycenter.dashboard.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Widget de un dashboard, en su orden. */
@Entity
@Table(name = "dashboard_widgets")
class DashboardWidget {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "dashboard_id")
	private Dashboard dashboard;

	private String widgetCode;

	private int position;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> config = new HashMap<>();

	protected DashboardWidget() {
	}

	DashboardWidget(Dashboard dashboard, String widgetCode) {
		this.dashboard = dashboard;
		this.widgetCode = widgetCode;
	}

	void place(int position, Map<String, Object> config) {
		this.position = position;
		this.config = new HashMap<>(config);
	}

	UUID getId() {
		return id;
	}

	String getWidgetCode() {
		return widgetCode;
	}

	Map<String, Object> getConfig() {
		return config;
	}

}
