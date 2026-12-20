package com.hobbycenter.system.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.search.SearchProvider;
import com.hobbycenter.shared.search.SearchProvider.SearchHit;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/** Búsqueda global (ADR-081): junta los resultados de cada módulo agrupados por tipo. */
@RestController
@RequestMapping("/api/v1")
class GlobalSearchController {

	private static final List<String> ORDER = List.of("ITEM", "PERSON", "SHOP", "COMMUNITY", "TOPIC");

	private final List<SearchProvider> providers;

	private final RateLimiter limiter;

	GlobalSearchController(List<SearchProvider> providers, RateLimiter limiter) {
		this.providers = providers.stream()
			.sorted(java.util.Comparator.comparingInt((SearchProvider p) -> ORDER.indexOf(p.type())))
			.toList();
		this.limiter = limiter;
	}

	record SearchGroupView(@Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) List<SearchHit> hits) {
	}

	record GlobalSearchView(@Schema(requiredMode = REQUIRED) String query,
			@Schema(requiredMode = REQUIRED) List<SearchGroupView> groups) {
	}

	/**
	 * @param types tipos a buscar (por defecto todos)
	 * @param hobby solo los items de ese hobby
	 * @param limit resultados por tipo (5 en las sugerencias, más en la página de resultados)
	 */
	@GetMapping("/search")
	GlobalSearchView searchEverything(@RequestParam String q, @RequestParam(required = false) List<String> types,
			@RequestParam(required = false) String hobby,
			@RequestParam(defaultValue = "5") int limit, HttpServletRequest request) {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		String key = "global-search|" + (viewer != null ? viewer.toString() : request.getRemoteAddr());
		if (!limiter.tryAcquire(key, 120, Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many searches, try again later");
		}
		String query = q == null ? "" : q.strip();
		List<SearchGroupView> groups = new ArrayList<>();
		if (query.length() >= 2) {
			int n = Math.clamp(limit, 1, 30);
			for (SearchProvider p : providers) {
				if (types == null || types.isEmpty() || types.contains(p.type())) {
					List<SearchHit> hits = p.search(query, hobby, viewer, n);
					if (!hits.isEmpty()) {
						groups.add(new SearchGroupView(p.type(), hits));
					}
				}
			}
		}
		return new GlobalSearchView(query, groups);
	}

}
