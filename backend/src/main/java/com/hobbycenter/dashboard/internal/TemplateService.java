package com.hobbycenter.dashboard.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.dashboard.internal.DashboardDtos.ShareTemplateRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.TemplateView;
import com.hobbycenter.dashboard.internal.DashboardTemplate.Slot;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/** Plantillas de dashboard: listado, publicar un dashboard como plantilla y gestión desde admin. */
@Service
@Transactional
class TemplateService {

	static final String SHARE_TEMPLATE = "dashboard.share_template";

	private final DashboardTemplateRepository templates;

	private final DashboardRepository dashboards;

	private final HobbyCatalog hobbies;

	private final EntitlementService entitlements;

	private final UserDirectory users;

	TemplateService(DashboardTemplateRepository templates, DashboardRepository dashboards, HobbyCatalog hobbies,
			EntitlementService entitlements, UserDirectory users) {
		this.templates = templates;
		this.dashboards = dashboards;
		this.hobbies = hobbies;
		this.entitlements = entitlements;
		this.users = users;
	}

	/** Públicas, globales o del hobby indicado (sin hobby: todas), y las propias. */
	@Transactional(readOnly = true)
	List<TemplateView> list(UUID userId, String hobbySlug) {
		UUID hobbyId = hobbySlug == null || hobbySlug.isBlank() ? null
				: hobbies.activeHobby(hobbySlug).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
		List<DashboardTemplate> visible = templates.findAllOrdered()
			.stream()
			.filter(t -> t.isPublic() || userId.equals(t.getAuthorUserId()))
			.filter(t -> hobbyId == null || t.getHobbyId() == null || t.getHobbyId().equals(hobbyId))
			.toList();
		return views(visible);
	}

	TemplateView share(UUID userId, UUID dashboardId, ShareTemplateRequest r) {
		entitlements.require(userId, SHARE_TEMPLATE);
		Dashboard dashboard = dashboards.findLive(dashboardId)
			.filter(d -> d.getUserId().equals(userId))
			.orElseThrow(() -> ApiException.notFound("Dashboard"));
		if (dashboard.getWidgets().isEmpty()) {
			throw ApiException.unprocessable("empty-dashboard", "An empty dashboard cannot be shared");
		}
		List<Slot> layout = slots(dashboard);
		Map<String, String> description = new HashMap<>();
		if (r.description() != null && !r.description().isBlank()) {
			description.put(I18n.FALLBACK, r.description().trim());
		}
		DashboardTemplate template = new DashboardTemplate(userId, Map.of(I18n.FALLBACK, r.name().trim()), description,
				dashboard.getHobbyId(), layout);
		templates.saveAndFlush(template);
		return views(List.of(template)).get(0);
	}

	/** Lo que se copia de un panel. Las notas son texto personal: se queda el widget, no el texto. */
	static List<Slot> slots(Dashboard dashboard) {
		return dashboard.getWidgets()
			.stream()
			.map(w -> new Slot(w.getWidgetCode(), w.getW(), w.getH(),
					w.getWidgetCode().equals("NOTE") ? Map.of() : w.getConfig()))
			.toList();
	}

	// --- Admin ----------------------------------------------------------------------

	@Transactional(readOnly = true)
	List<TemplateView> all() {
		return views(templates.findAllOrdered());
	}

	/** Aprobar (pública) u ocultar; en ambos casos queda revisada. */
	TemplateView setPublic(UUID id, boolean isPublic) {
		DashboardTemplate template = templates.findById(id).orElseThrow(() -> ApiException.notFound("Template"));
		template.review(isPublic, java.time.Instant.now());
		return views(List.of(template)).get(0);
	}

	void delete(UUID id) {
		DashboardTemplate template = templates.findById(id).orElseThrow(() -> ApiException.notFound("Template"));
		if (template.getCode() != null) {
			throw ApiException.unprocessable("system-template", "System templates cannot be deleted");
		}
		templates.delete(template);
	}

	private List<TemplateView> views(List<DashboardTemplate> list) {
		Map<UUID, PublicUser> authors = users.byIds(list.stream()
			.map(DashboardTemplate::getAuthorUserId)
			.filter(java.util.Objects::nonNull)
			.toList());
		return list.stream().map(t -> {
			Optional<HobbySummary> hobby = t.getHobbyId() == null ? Optional.empty()
					: hobbies.activeHobbies().stream().filter(h -> h.id().equals(t.getHobbyId())).findFirst();
			PublicUser author = t.getAuthorUserId() == null ? null : authors.get(t.getAuthorUserId());
			return new TemplateView(t.getId(), I18n.resolve(t.getNameI18n()), I18n.resolve(t.getDescriptionI18n()),
					hobby.map(HobbySummary::slug).orElse(null), t.layout().stream().map(Slot::widget).toList(),
					author == null ? null : author.username(), t.getCode() != null, t.isPublic(), t.getCreatedAt(),
					t.pendingReview());
		}).toList();
	}

}
