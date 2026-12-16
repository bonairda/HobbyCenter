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

import com.hobbycenter.shared.admin.SetupChecks;
import com.hobbycenter.shared.admin.SetupChecks.SetupCheck;

/** Puesta en marcha (ADR-110): junta las comprobaciones de cada módulo que quien mira puede atender. */
@RestController
@RequestMapping("/api/v1")
class SetupController {

	private final List<SetupChecks> sources;

	SetupController(List<SetupChecks> sources) {
		this.sources = sources;
	}

	@GetMapping("/admin/setup/checks")
	@PreAuthorize("hasAuthority('admin.access')")
	List<SetupCheck> listSetupChecks() {
		Set<String> granted = SecurityContextHolder.getContext()
			.getAuthentication()
			.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.collect(Collectors.toSet());
		return sources.stream()
			.flatMap(s -> s.setupChecks().stream())
			.filter(c -> c.permission() == null || granted.contains(c.permission()))
			.sorted(Comparator.comparing(SetupCheck::level).thenComparingInt(SetupCheck::order))
			.toList();
	}

}
