package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.entitlements.RequiresFeature;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Tiendas y su equipo (ADR-076). */
@RestController
@RequestMapping("/api/v1")
class ShopsController {

	private final ShopService shops;

	private final UserDirectory users;

	private final ShopInsights stats;

	ShopsController(ShopService shops, UserDirectory users, ShopInsights stats) {
		this.shops = shops;
		this.users = users;
		this.stats = stats;
	}

	record ShopRequest(@NotBlank @Size(max = 80) String name,
			@Size(min = 3, max = 50) @Pattern(regexp = "^[a-z0-9-]*$") String slug, @Size(max = 2000) String description,
			UUID logoFileId, @Size(max = 80) String city, @Size(max = 200) String address,
			@Size(max = 2) String country, @Size(max = 300) String website, @Size(max = 30) String phone,
			@Email @Size(max = 200) String email, @Size(max = 500) String openingHours,
			@jakarta.validation.constraints.DecimalMin("-90") @jakarta.validation.constraints.DecimalMax("90") Double latitude,
			@jakarta.validation.constraints.DecimalMin("-180") @jakarta.validation.constraints.DecimalMax("180") Double longitude) {

		ShopService.ShopData data() {
			return new ShopService.ShopData(name, description, logoFileId, city, address, country, website, phone,
					email, openingHours, latitude, longitude);
		}

	}

	/** @param myRole papel de quien mira (null si no es miembro) */
	record ShopView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String description, UUID logoFileId, String logoUrl,
			String city, String address, String country, String website, String phone, String email,
			String openingHours, @Schema(requiredMode = REQUIRED) boolean verified,
			@Schema(requiredMode = REQUIRED) Instant createdAt, String myRole, Double latitude, Double longitude,
			Double ratingAvg, @Schema(requiredMode = REQUIRED) int ratingCount) {

		static ShopView of(ShopService.Shop s, ShopRole role) {
			return new ShopView(s.id(), s.slug(), s.name(), s.description(), s.logoFileId(),
					FileCatalog.thumbUrl(s.logoFileId()), s.city(), s.address(), s.country(), s.website(), s.phone(),
					s.email(), s.openingHours(), s.verified(), s.createdAt(), role == null ? null : role.name(),
					s.latitude(), s.longitude(), s.ratingAvg(), s.ratingCount());
		}

	}

	record MyShopView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String logoUrl,
			@Schema(requiredMode = REQUIRED) boolean verified, @Schema(requiredMode = REQUIRED) String role) {
	}

	record ShopMemberView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			@Schema(requiredMode = REQUIRED) String role, @Schema(requiredMode = REQUIRED) Instant since,
			@Schema(requiredMode = REQUIRED, description = "Invitación sin aceptar todavía") boolean pending) {
	}

	record ShopInvitationView(@Schema(requiredMode = REQUIRED) UUID shopId, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String logoUrl, @Schema(requiredMode = REQUIRED) String role,
			String invitedBy, @Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	record ShopMemberRequest(@NotBlank String username, @NotNull ShopRole role) {
	}

	@GetMapping("/me/shops")
	List<MyShopView> listMyShops() {
		return shops.mine(CurrentUser.id())
			.stream()
			.map((m) -> new MyShopView(m.shopId(), m.slug(), m.name(), FileCatalog.thumbUrl(m.logoFileId()),
					m.verified(), m.role().name()))
			.toList();
	}

	@PostMapping("/shops")
	@ResponseStatus(HttpStatus.CREATED)
	@RequiresFeature("shop.manage")
	ShopView createShop(@Valid @RequestBody ShopRequest request) {
		return ShopView.of(shops.create(CurrentUser.id(), request.data(), request.slug()), ShopRole.OWNER);
	}

	/** Página pública; una tienda suspendida solo la ve su equipo. */
	@GetMapping("/shops/{slug}")
	ShopView getShop(@PathVariable String slug) {
		ShopService.Shop shop = shops.bySlug(slug)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found"));
		ShopRole role = shops.role(shop.id(), CurrentUser.idIfPresent().orElse(null)).orElse(null);
		if (!"ACTIVE".equals(shop.status()) && role == null) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found");
		}
		if (role == null) {
			stats.countView(shop.id());
		}
		return ShopView.of(shop, role);
	}

	@PutMapping("/shops/{id}")
	ShopView updateShop(@PathVariable UUID id, @Valid @RequestBody ShopRequest request) {
		UUID me = CurrentUser.id();
		ShopService.Shop shop = shops.update(id, me, request.data());
		return ShopView.of(shop, shops.role(id, me).orElse(null));
	}

	@GetMapping("/shops/{id}/members")
	List<ShopMemberView> listShopMembers(@PathVariable UUID id) {
		List<ShopService.Member> members = shops.members(id, CurrentUser.id());
		List<ShopMemberView> views = new java.util.ArrayList<>(memberViews(members, false));
		views.addAll(memberViews(shops.invited(id, CurrentUser.id()), true));
		return views;
	}

	private List<ShopMemberView> memberViews(List<ShopService.Member> members, boolean pending) {
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(members.stream().map(ShopService.Member::userId).toList());
		return members.stream().filter((m) -> known.containsKey(m.userId())).map((m) -> {
			UserDirectory.PublicUser u = known.get(m.userId());
			return new ShopMemberView(u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId()),
					m.role().name(), m.since(), pending);
		}).toList();
	}

	@GetMapping("/me/shop-invitations")
	List<ShopInvitationView> listMyShopInvitations() {
		List<ShopService.Invitation> all = shops.invitations(CurrentUser.id());
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(all.stream().map(ShopService.Invitation::invitedBy).toList());
		return all.stream()
			.map((i) -> new ShopInvitationView(i.shopId(), i.slug(), i.name(), FileCatalog.thumbUrl(i.logoFileId()),
					i.role().name(), known.containsKey(i.invitedBy()) ? known.get(i.invitedBy()).username() : null,
					i.createdAt()))
			.toList();
	}

	@PostMapping("/me/shop-invitations/{shopId}/accept")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void acceptShopInvitation(@PathVariable UUID shopId) {
		shops.answerInvitation(shopId, CurrentUser.id(), true);
	}

	@DeleteMapping("/me/shop-invitations/{shopId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void declineShopInvitation(@PathVariable UUID shopId) {
		shops.answerInvitation(shopId, CurrentUser.id(), false);
	}

	@PutMapping("/shops/{id}/members")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void setShopMember(@PathVariable UUID id, @Valid @RequestBody ShopMemberRequest request) {
		shops.setMember(id, CurrentUser.id(), request.username(), request.role());
	}

	@DeleteMapping("/shops/{id}/members/{username}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeShopMember(@PathVariable UUID id, @PathVariable String username) {
		shops.removeMember(id, CurrentUser.id(), username);
	}

}
