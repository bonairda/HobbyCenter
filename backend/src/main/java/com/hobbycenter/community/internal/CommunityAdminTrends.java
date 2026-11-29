package com.hobbycenter.community.internal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Mensajes en los foros por día (tendencias del resumen de administración, ADR-087). */
@Component
class CommunityAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	CommunityAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("forumPosts", "forum", null, 30, DailyCounts.of(jdbc, """
					SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM posts WHERE created_at >= :from GROUP BY 1
					""", from)));
	}

}
