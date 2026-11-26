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

	AdminOverviewController(List<AdminMetrics> sources) {
		this.sources = sources;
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
