package com.hobbycenter.news.internal;

import java.util.List;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.news.internal.NewsDtos.FetchResultView;
import com.hobbycenter.news.internal.NewsDtos.NewsSourceRequest;
import com.hobbycenter.news.internal.NewsDtos.NewsSourceView;
import com.hobbycenter.news.internal.NewsDtos.NewsView;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

/** Noticias: lectura pública y administración de fuentes ({@code news.manage}, ADR-048). */
@RestController
@RequestMapping("/api/v1")
class NewsController {

	private final NewsService service;

	private final NewsSummaries summaries;

	NewsController(NewsService service, NewsSummaries summaries) {
		this.service = service;
		this.summaries = summaries;
	}

	record NewsSummaryView(@io.swagger.v3.oas.annotations.media.Schema(
			requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<String> points) {
	}

	/** Resumen con IA en el idioma del usuario (solo Premium; se guarda para los siguientes). */
	@PostMapping("/news/{id}/summary")
	NewsSummaryView summarizeNews(@PathVariable UUID id) {
		return new NewsSummaryView(summaries.summarize(com.hobbycenter.shared.security.CurrentUser.id(), id));
	}

	/**
	 * Noticias visibles, de la más reciente a la más antigua.
	 * @param hobby slug de un hobby con el módulo NEWS; sin él, de todos
	 * @param section sección del hobby (p. ej. un juego de cartas, ADR-124)
	 * @param item solo las relacionadas con ese item
	 */
	@GetMapping("/news")
	PageResponse<NewsView> listNews(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section,
			@RequestParam(required = false) UUID item,
			@RequestParam(required = false) String language, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return service.list(hobby, section, item, language, page, size);
	}

	/** Relaciona a mano una noticia con un item publicado de su hobby. */
	@PutMapping("/admin/news/{id}/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('news.manage')")
	void linkNewsItem(@PathVariable UUID id, @PathVariable UUID itemId) {
		service.link(id, itemId, true);
	}

	@DeleteMapping("/admin/news/{id}/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('news.manage')")
	void unlinkNewsItem(@PathVariable UUID id, @PathVariable UUID itemId) {
		service.link(id, itemId, false);
	}

	/** Oculta una noticia de la plataforma (no se vuelve a importar). */
	@DeleteMapping("/admin/news/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('news.manage')")
	void hideNews(@PathVariable UUID id) {
		service.hide(id);
	}

	@GetMapping("/admin/news-sources")
	@PreAuthorize("hasAuthority('news.manage')")
	List<NewsSourceView> listNewsSources() {
		return service.sources();
	}

	@PostMapping("/admin/news-sources")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('news.manage')")
	NewsSourceView createNewsSource(@RequestBody NewsSourceRequest request) {
		return service.create(request, CurrentUser.id());
	}

	@PutMapping("/admin/news-sources/{id}")
	@PreAuthorize("hasAuthority('news.manage')")
	NewsSourceView updateNewsSource(@PathVariable UUID id, @RequestBody NewsSourceRequest request) {
		return service.update(id, request, CurrentUser.id());
	}

	/** Borra la fuente y todas sus noticias. */
	@DeleteMapping("/admin/news-sources/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('news.manage')")
	void deleteNewsSource(@PathVariable UUID id) {
		service.delete(id);
	}

	/**
	 * @param sources fuentes leídas
	 * @param created noticias nuevas
	 * @param failed nombres de las que han fallado
	 */
	record NewsFetchAllView(@Schema(requiredMode = REQUIRED) int sources, @Schema(requiredMode = REQUIRED) int created,
			@Schema(requiredMode = REQUIRED) List<String> failed) {
	}

	/** Lee ahora todas las fuentes activas (ADR-318). */
	@PostMapping("/admin/news-sources/fetch")
	@PreAuthorize("hasAuthority('news.manage')")
	NewsFetchAllView fetchAllNewsSources() {
		NewsService.FetchAll r = service.fetchAll();
		return new NewsFetchAllView(r.sources(), r.created(), r.failed());
	}

	/** Importa la fuente ahora (aunque esté inactiva) y devuelve el resultado. */
	@PostMapping("/admin/news-sources/{id}/fetch")
	@PreAuthorize("hasAuthority('news.manage')")
	FetchResultView fetchNewsSource(@PathVariable UUID id) {
		return service.fetchNow(id);
	}

}
