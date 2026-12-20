package com.hobbycenter.shops.internal;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/** Tiendas de las que la persona es miembro o que sigue (exportación RGPD y baja). */
@Component
class ShopsPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	ShopsPersonalData(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String section() {
		return "shops";
	}

	@Override
	public Object export(UUID userId) {
		return java.util.Map.of("memberships", memberships(userId), "following", jdbc.sql(
				"SELECT s.name, f.created_at FROM shop_followers f JOIN shops s ON s.id = f.shop_id WHERE f.user_id = :u")
			.param("u", userId).query().listOfRows(), "reservations", jdbc.sql("""
				SELECT r.item_title, s.name AS shop, r.kind, r.quantity, r.price_cents, r.shipping_cents, r.currency, r.status,
				       r.fulfilment, r.payment_method, r.ship_name, r.ship_address, r.ship_phone, r.message, r.created_at
				FROM shop_reservations r JOIN shops s ON s.id = r.shop_id WHERE r.user_id = :u ORDER BY r.created_at
				""").param("u", userId).query().listOfRows(), "messages", jdbc.sql(
				"SELECT body, created_at FROM shop_reservation_messages WHERE author_id = :u ORDER BY created_at")
			.param("u", userId).query().listOfRows(), "reviews", jdbc.sql(
				"SELECT s.name AS shop, r.rating, r.body, r.created_at FROM shop_reviews r JOIN shops s ON s.id = r.shop_id WHERE r.user_id = :u")
			.param("u", userId).query().listOfRows(), "events", jdbc.sql(
				"SELECT e.title, e.starts_at, g.created_at FROM shop_event_signups g JOIN shop_events e ON e.id = g.event_id WHERE g.user_id = :u")
			.param("u", userId).query().listOfRows());
	}

	private Object memberships(UUID userId) {
		return jdbc.sql("""
				SELECT s.slug, s.name, m.role, m.created_at FROM shop_members m JOIN shops s ON s.id = m.shop_id
				WHERE m.user_id = :u ORDER BY m.created_at
				""").param("u", userId).query().listOfRows();
	}

	/** Al darse de baja deja de ser miembro; la tienda queda para moderación si se queda sin equipo. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM shop_members WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM shop_invitations WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM shop_followers WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM shop_reservation_messages WHERE author_id = :u").param("u", e.userId()).update();
		jdbc.sql("UPDATE shop_reservations SET ship_name = NULL, ship_address = NULL, ship_phone = NULL WHERE user_id = :u")
			.param("u", e.userId())
			.update();
		jdbc.sql("DELETE FROM shop_event_signups WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM shop_reviews WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM shop_reservations WHERE user_id = :u AND status NOT IN ('PENDING', 'CONFIRMED')")
			.param("u", e.userId()).update();
		jdbc.sql("UPDATE shop_reservations SET status = 'CANCELLED' WHERE user_id = :u").param("u", e.userId()).update();
	}

}
