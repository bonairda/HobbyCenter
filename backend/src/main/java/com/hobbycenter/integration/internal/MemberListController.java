package com.hobbycenter.integration.internal;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

/** Claves de las webs de las que se leen listas (ADR-135); las listas se leen al importar la colección. */
@RestController
@RequestMapping("/api/v1/admin/member-lists")
@PreAuthorize("hasAuthority('integration.manage')")
class MemberListController {

	private final MemberListService service;

	MemberListController(MemberListService service) {
		this.service = service;
	}

	record MemberListKeyView(@Schema(requiredMode = RequiredMode.REQUIRED) String source,
			@Schema(requiredMode = RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = RequiredMode.REQUIRED) boolean hasKey) {
	}

	record MemberListKeyRequest(String apiKey) {
	}

	@GetMapping
	List<MemberListKeyView> listMemberListKeys() {
		return service.keys().stream().map(k -> new MemberListKeyView(k.code(), k.name(), k.hasKey())).toList();
	}

	@PutMapping("/{source}")
	List<MemberListKeyView> updateMemberListKey(@PathVariable String source, @RequestBody MemberListKeyRequest r) {
		service.saveKey(source, r.apiKey(), CurrentUser.id());
		return listMemberListKeys();
	}

}
