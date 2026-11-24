package com.hobbycenter.system.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Novedades de cada versión: públicas (texto en el idioma de la petición) y su edición. */
@RestController
@RequestMapping("/api/v1")
class ReleasesController {

	private final ReleaseNotes notes;

	ReleasesController(ReleaseNotes notes) {
		this.notes = notes;
	}

	record ReleaseSummaryView(@Schema(requiredMode = REQUIRED) String version,
			@Schema(requiredMode = REQUIRED) LocalDate releasedOn, @Schema(requiredMode = REQUIRED) String title) {
	}

	record ReleaseChangeView(@Schema(requiredMode = REQUIRED) String type, @Schema(requiredMode = REQUIRED) String text) {
	}

	record ReleaseView(@Schema(requiredMode = REQUIRED) String version,
			@Schema(requiredMode = REQUIRED) LocalDate releasedOn, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) boolean latest,
			@Schema(requiredMode = REQUIRED) List<ReleaseChangeView> changes) {
	}

	record AdminReleaseChange(@Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) Map<String, String> text) {
	}

	record AdminReleaseView(@Schema(requiredMode = REQUIRED) String version,
			@Schema(requiredMode = REQUIRED) LocalDate releasedOn, @Schema(requiredMode = REQUIRED) Map<String, String> title,
			@Schema(requiredMode = REQUIRED) List<AdminReleaseChange> changes,
			@Schema(requiredMode = REQUIRED) boolean published) {
	}

	record ReleaseRequest(LocalDate releasedOn, Map<String, String> title, List<AdminReleaseChange> changes,
			boolean published) {
	}

	/** Versiones publicadas, la más reciente primero. */
	@GetMapping("/releases")
	List<ReleaseSummaryView> listReleases() {
		return notes.published()
			.stream()
			.map(r -> new ReleaseSummaryView(r.version(), r.releasedOn(), I18n.resolve(r.title())))
			.toList();
	}

	/** Última versión publicada (404 si no hay ninguna). */
	@GetMapping("/releases/latest")
	ReleaseView getLatestRelease() {
		return view(notes.latest());
	}

	@GetMapping("/releases/{version}")
	ReleaseView getRelease(@PathVariable String version) {
		return view(notes.publishedVersion(version));
	}

	@GetMapping("/admin/releases")
	@PreAuthorize("hasAuthority('system.release.manage')")
	List<AdminReleaseView> listAdminReleases() {
		return notes.all().stream().map(ReleasesController::adminView).toList();
	}

	@PutMapping("/admin/releases/{version}")
	@PreAuthorize("hasAuthority('system.release.manage')")
	AdminReleaseView saveRelease(@PathVariable String version, @RequestBody ReleaseRequest r) {
		List<ReleaseNotes.Change> changes = r.changes() == null ? null
				: r.changes().stream().map(c -> c == null ? null : new ReleaseNotes.Change(c.type(), c.text())).toList();
		return adminView(notes.save(version, r.releasedOn(), r.title(), changes, r.published(), CurrentUser.id()));
	}

	@DeleteMapping("/admin/releases/{version}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('system.release.manage')")
	void deleteRelease(@PathVariable String version) {
		notes.delete(version);
	}

	private ReleaseView view(ReleaseNotes.Release r) {
		boolean latest = notes.published().stream().findFirst().map(l -> l.version().equals(r.version())).orElse(false);
		return new ReleaseView(r.version(), r.releasedOn(), I18n.resolve(r.title()), latest,
				r.changes().stream().map(c -> new ReleaseChangeView(c.type(), I18n.resolve(c.text()))).toList());
	}

	private static AdminReleaseView adminView(ReleaseNotes.Release r) {
		return new AdminReleaseView(r.version(), r.releasedOn(), r.title(),
				r.changes().stream().map(c -> new AdminReleaseChange(c.type(), c.text())).toList(), r.published());
	}

}
