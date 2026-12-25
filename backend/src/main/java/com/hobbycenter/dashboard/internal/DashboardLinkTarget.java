package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardView;
import com.hobbycenter.shared.links.LinkTarget;

/** Enlaces a un dashboard público. */
@Component
class DashboardLinkTarget implements LinkTarget {

	private final DashboardService dashboards;

	DashboardLinkTarget(DashboardService dashboards) {
		this.dashboards = dashboards;
	}

	@Override
	public Optional<LinkCard> resolve(List<String> path, UUID viewer) {
		if (path.size() != 2 || !path.get(0).equals("d")) {
			return Optional.empty();
		}
		DashboardView d = dashboards.publicDashboard(UUID.fromString(path.get(1)), Optional.of(viewer));
		return Optional.of(new LinkCard("DASHBOARD", d.name(), "@" + d.ownerUsername(), null));
	}

}
