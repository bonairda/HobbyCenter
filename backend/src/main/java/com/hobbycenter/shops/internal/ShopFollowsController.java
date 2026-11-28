package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/** Seguir una tienda: sus eventos y productos nuevos llegan en el resumen por email (ADR-083). */
@RestController
@RequestMapping("/api/v1/shops/{id}/follow")
class ShopFollowsController {

	private final JdbcClient jdbc;

	private final Clock clock;

	ShopFollowsController(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** @param following si quien mira la sigue (false sin sesión) */
	record ShopFollowView(@Schema(requiredMode = REQUIRED) boolean following,
			@Schema(requiredMode = REQUIRED) long followers) {
	}

	@GetMapping
	ShopFollowView getShopFollow(@PathVariable UUID id) {
		requireActive(id);
		return view(id, CurrentUser.idIfPresent().orElse(null));
	}

	@PutMapping
	@Transactional
	ShopFollowView followShop(@PathVariable UUID id) {
		requireActive(id);
		UUID user = CurrentUser.id();
		jdbc.sql("INSERT INTO shop_followers (shop_id, user_id, created_at) VALUES (:s, :u, :at) ON CONFLICT DO NOTHING")
			.param("s", id)
			.param("u", user)
			.param("at", Timestamp.from(clock.instant()))
			.update();
		return view(id, user);
	}

	@DeleteMapping
	@Transactional
	ShopFollowView unfollowShop(@PathVariable UUID id) {
		UUID user = CurrentUser.id();
		jdbc.sql("DELETE FROM shop_followers WHERE shop_id = :s AND user_id = :u").param("s", id).param("u", user).update();
		return view(id, user);
	}

	private void requireActive(UUID id) {
		boolean active = jdbc.sql("SELECT count(*) > 0 FROM shops WHERE id = :id AND status = 'ACTIVE'")
			.param("id", id)
			.query(Boolean.class)
			.single();
		if (!active) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found");
		}
	}

	private ShopFollowView view(UUID shop, UUID user) {
		long followers = jdbc.sql("SELECT count(*) FROM shop_followers WHERE shop_id = :s")
			.param("s", shop)
			.query(Long.class)
			.single();
		boolean following = user != null && jdbc
			.sql("SELECT count(*) > 0 FROM shop_followers WHERE shop_id = :s AND user_id = :u")
			.param("s", shop)
			.param("u", user)
			.query(Boolean.class)
			.single();
		return new ShopFollowView(following, followers);
	}

}
