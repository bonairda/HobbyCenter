package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.files.FileCatalog;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Moderación de tiendas: insignia de verificada y suspensión (ADR-075). */
@RestController
@RequestMapping("/api/v1")
class AdminShopsController {

	private final ShopService shops;

	AdminShopsController(ShopService shops) {
		this.shops = shops;
	}

	record AdminShopView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String city, String logoUrl,
			@Schema(requiredMode = REQUIRED) boolean verified, @Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) long members,
			@Schema(requiredMode = REQUIRED) long products) {
	}

	record ShopVerificationRequest(@NotNull Boolean verified) {
	}

	record ShopStatusRequest(@NotNull @Pattern(regexp = "^(ACTIVE|SUSPENDED)$") String status) {
	}

	@GetMapping("/admin/shops")
	@PreAuthorize("hasAuthority('shop.moderate')")
	List<AdminShopView> listAdminShops(@RequestParam(required = false) Boolean verified,
			@RequestParam(required = false) String q) {
		return shops.adminList(verified, q)
			.stream()
			.map((s) -> new AdminShopView(s.id(), s.slug(), s.name(), s.city(), FileCatalog.thumbUrl(s.logoFileId()),
					s.verified(), s.status(), s.createdAt(), s.members(), s.products()))
			.toList();
	}

	@PutMapping("/admin/shops/{id}/verification")
	@PreAuthorize("hasAuthority('shop.moderate')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void setShopVerification(@PathVariable UUID id, @Valid @RequestBody ShopVerificationRequest request) {
		shops.setVerified(id, request.verified());
	}

	@PutMapping("/admin/shops/{id}/status")
	@PreAuthorize("hasAuthority('shop.moderate')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void setShopStatus(@PathVariable UUID id, @Valid @RequestBody ShopStatusRequest request) {
		shops.setStatus(id, request.status());
	}

}
