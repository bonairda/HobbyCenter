package com.hobbycenter.system.internal;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.admin.AdminMetrics;
import com.hobbycenter.shared.admin.AdminMetrics.AdminMetric;

/**
 * Resumen del panel (ADR-072): junta las cifras de cada módulo y deja solo las que quien mira
 * puede atender con sus permisos.
 */
@RestController
@RequestMapping("/api/v1")
class AdminOverviewController {

	private final List<AdminMetrics> sources;

	private final List<com.hobbycenter.shared.admin.AdminTrends> trendSources;

	AdminOverviewController(List<AdminMetrics> sources, List<com.hobbycenter.shared.admin.AdminTrends> trendSources) {
		this.sources = sources;
		this.trendSources = trendSources;
	}

	/** @param from primer día de las series (UTC) */
	record AdminTrendsView(@io.swagger.v3.oas.annotations.media.Schema(
			requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) java.time.LocalDate from,
			@io.swagger.v3.oas.annotations.media.Schema(
					requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<com.hobbycenter.shared.admin.AdminTrends.AdminTrend> series) {
	}

	/** Series diarias de los últimos {@code days} días (7-90) que permiten los permisos de quien mira. */
	@GetMapping("/admin/overview/trends")
	@PreAuthorize("hasAuthority('admin.access')")
	AdminTrendsView getAdminTrends(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "60") int days) {
		Set<String> granted = SecurityContextHolder.getContext()
			.getAuthentication()
			.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.collect(Collectors.toSet());
		java.time.LocalDate from = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(Math.clamp(days, 7, 90) - 1L);
		return new AdminTrendsView(from, trendSources.stream()
			.flatMap(s -> s.trends(from).stream())
			.filter(t -> t.permission() == null || granted.contains(t.permission()))
			.sorted(Comparator.comparingInt(com.hobbycenter.shared.admin.AdminTrends.AdminTrend::order))
			.toList());
	}

	@GetMapping("/admin/overview")
	@PreAuthorize("hasAuthority('admin.access')")
	List<AdminMetric> getAdminOverview() {
		Set<String> granted = SecurityContextHolder.getContext()
			.getAuthentication()
			.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.collect(Collectors.toSet());
		return sources.stream()
			.flatMap((s) -> s.metrics().stream())
			.filter((m) -> m.permission() == null || granted.contains(m.permission()))
			.sorted(Comparator.comparing(AdminMetric::group).thenComparingInt(AdminMetric::order))
			.toList();
	}

}
