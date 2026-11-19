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

/** Widget colocado en un dashboard. {@code x, y} los calcula {@link GridLayout}. */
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

	private int x;

	private int y;

	private int w;

	private int h;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> config = new HashMap<>();

	protected DashboardWidget() {
	}

	DashboardWidget(Dashboard dashboard, String widgetCode) {
		this.dashboard = dashboard;
		this.widgetCode = widgetCode;
	}

	void place(int position, GridLayout.Cell cell, Map<String, Object> config) {
		this.position = position;
		this.x = cell.x();
		this.y = cell.y();
		this.w = cell.w();
		this.h = cell.h();
		this.config = new HashMap<>(config);
	}

	UUID getId() {
		return id;
	}

	String getWidgetCode() {
		return widgetCode;
	}

	int getX() {
		return x;
	}

	int getY() {
		return y;
	}

	int getW() {
		return w;
	}

	int getH() {
		return h;
	}

	Map<String, Object> getConfig() {
		return config;
	}

}
