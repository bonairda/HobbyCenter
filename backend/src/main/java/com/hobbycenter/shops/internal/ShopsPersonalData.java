package com.hobbycenter.shops.internal;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/** Tiendas de las que la persona es miembro (exportación RGPD y baja). */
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
		return jdbc.sql("""
				SELECT s.slug, s.name, m.role, m.created_at FROM shop_members m JOIN shops s ON s.id = m.shop_id
				WHERE m.user_id = :u ORDER BY m.created_at
				""").param("u", userId).query().listOfRows();
	}

	/** Al darse de baja deja de ser miembro; la tienda queda para moderación si se queda sin equipo. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM shop_members WHERE user_id = :u").param("u", e.userId()).update();
	}

}
