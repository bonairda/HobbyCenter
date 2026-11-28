package com.hobbycenter.content.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Propuestas por revisar, items incompletos (ADR-082) e items publicados. */
@Component
class ContentAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	private final CatalogQualityService quality;

	ContentAdminMetrics(JdbcClient jdbc, CatalogQualityService quality) {
		this.jdbc = jdbc;
		this.quality = quality;
	}

	@Override
	public List<AdminMetric> metrics() {
		long pending = jdbc.sql("SELECT count(*) FROM items WHERE status = 'PENDING_REVIEW' AND deleted_at IS NULL")
			.query(Long.class)
			.single();
		long published = jdbc.sql("SELECT count(*) FROM items WHERE status = 'PUBLISHED' AND deleted_at IS NULL")
			.query(Long.class)
			.single();
		return List.of(
				new AdminMetric("pendingItems", Group.ATTENTION, pending, "pending_actions", "/admin/items/pending",
						"content.item.moderate", 10),
				new AdminMetric("incompleteItems", Group.ATTENTION, quality.countIncomplete(), "fact_check",
						"/admin/catalog-quality", "content.item.moderate", 15),
				new AdminMetric("publishedItems", Group.ACTIVITY, published, "category", "/admin/items",
						"content.item.write", 30));
	}

}
