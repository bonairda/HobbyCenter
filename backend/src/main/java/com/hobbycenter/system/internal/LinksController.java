package com.hobbycenter.system.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.links.LinkTarget;
import com.hobbycenter.shared.links.LinkTarget.LinkCard;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/** Título e imagen de los enlaces a la propia app, para enseñarlos como tarjeta (ADR-315). */
@RestController
@RequestMapping("/api/v1")
class LinksController {

	private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1");

	private final List<LinkTarget> targets;

	private final RateLimiter limiter;

	private final String ownHost;

	LinksController(List<LinkTarget> targets, RateLimiter limiter,
			@Value("${hobbycenter.notification.frontend-url:http://localhost:4200}") String frontendUrl) {
		this.targets = targets;
		this.limiter = limiter;
		this.ownHost = URI.create(frontendUrl).getHost();
	}

	/** @param urls rutas de la app ({@code /c/pokemon}) o direcciones completas; las de fuera se ignoran */
	record LinkCardsRequest(@NotNull @Size(max = 30) List<@NotNull @Size(max = 2000) String> urls) {
	}

	/** @param route ruta de la app, con sus parámetros */
	record LinkCardView(@Schema(requiredMode = REQUIRED) String url, @Schema(requiredMode = REQUIRED) String route,
			@Schema(requiredMode = REQUIRED) LinkCard card) {
	}

	/** Solo vuelven los que quien pregunta puede ver. No cambia nada (es POST para que las rutas no queden en registros). */
	@PostMapping("/links/cards")
	List<LinkCardView> resolveLinkCards(@Valid @RequestBody LinkCardsRequest request) {
		UUID viewer = CurrentUser.id();
		if (!limiter.tryAcquire("link-cards|" + viewer, 120, Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many links, try again later");
		}
		List<LinkCardView> found = new ArrayList<>();
		for (String url : request.urls().stream().distinct().toList()) {
			String route = route(url);
			if (route != null) {
				card(route, viewer).ifPresent(c -> found.add(new LinkCardView(url, route, c)));
			}
		}
		return found;
	}

	private Optional<LinkCard> card(String route, UUID viewer) {
		List<String> path = Arrays.stream(route.split("[?#]", 2)[0].split("/")).filter(p -> !p.isEmpty()).toList();
		for (LinkTarget target : targets) {
			try {
				Optional<LinkCard> card = target.resolve(path, viewer);
				if (card.isPresent()) {
					return card;
				}
			}
			catch (ApiException | IllegalArgumentException ex) {
				// No existe, no puede verlo o el id está mal escrito: se queda como enlace normal
				return Optional.empty();
			}
		}
		return Optional.empty();
	}

	/** La ruta si es de esta app; null si es de otra web. */
	private String route(String url) {
		if (url.startsWith("/")) {
			return url.startsWith("//") ? null : url;
		}
		try {
			URI uri = URI.create(url);
			String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
			if (!host.equalsIgnoreCase(ownHost) && !LOCAL.contains(host) || uri.getRawPath() == null
					|| !uri.getRawPath().startsWith("/") || uri.getRawPath().startsWith("//")) {
				return null;
			}
			return uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
					+ (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
