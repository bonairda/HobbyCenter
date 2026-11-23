package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.AccountEmailTemplates;
import com.hobbycenter.identity.application.AccountEmailTemplates.Template;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Textos de los emails de cuenta (verificación, recuperación) en /admin/notifications. */
@RestController
@RequestMapping("/api/v1/admin")
class AccountEmailsController {

	record AccountEmailView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> subject,
			@Schema(requiredMode = REQUIRED) Map<String, String> intro,
			@Schema(requiredMode = REQUIRED) Map<String, String> button,
			@Schema(requiredMode = REQUIRED) Map<String, String> outro,
			@Schema(requiredMode = REQUIRED) Instant updatedAt) {

		static AccountEmailView of(Template t) {
			return new AccountEmailView(t.code(), t.subject(), t.intro(), t.button(), t.outro(), t.updatedAt());
		}

	}

	record AccountEmailRequest(Map<String, String> subject, Map<String, String> intro, Map<String, String> button,
			Map<String, String> outro) {
	}

	private final AccountEmailTemplates templates;

	private final Clock clock;

	AccountEmailsController(AccountEmailTemplates templates, Clock clock) {
		this.templates = templates;
		this.clock = clock;
	}

	@GetMapping("/account-emails")
	@PreAuthorize("hasAuthority('config.read')")
	List<AccountEmailView> listAccountEmails() {
		return templates.all().stream().map(AccountEmailView::of).toList();
	}

	@PutMapping("/account-emails/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	AccountEmailView updateAccountEmail(@PathVariable String code, @RequestBody AccountEmailRequest request) {
		return AccountEmailView.of(templates.update(code, request.subject(), request.intro(), request.button(),
				request.outro(), CurrentUser.id(), clock.instant()));
	}

}
