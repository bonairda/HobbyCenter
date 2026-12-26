package com.hobbycenter.raffle.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.shared.admin.AdminMetrics;

/** Lo que Raffle da a los demás: imágenes en uso, datos personales y lo que espera a sortearse. */
@Component
class RaffleContributions implements FileReferences, PersonalDataContributor, AdminMetrics {

	private final JdbcClient jdbc;

	RaffleContributions(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		return fileIds.isEmpty() ? Set.of()
				: new HashSet<>(jdbc.sql("SELECT image_file_id FROM raffles WHERE image_file_id IN (:ids)")
					.param("ids", fileIds)
					.query(UUID.class)
					.list());
	}

	@Override
	public String section() {
		return "raffles";
	}

	@Override
	public Object export(UUID userId) {
		return Map.of("entered", jdbc.sql("""
				SELECT r.title_i18n ->> 'es' AS title, e.created_at, e.won FROM raffle_entries e
				JOIN raffles r ON r.id = e.raffle_id WHERE e.user_id = :u ORDER BY e.created_at
				""").param("u", userId).query().listOfRows(), "organized", jdbc.sql("""
				SELECT title_i18n ->> 'es' AS title, starts_at, ends_at, prizes FROM raffles
				WHERE owner_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows());
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM raffles WHERE owner_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM raffle_entries WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM raffle_invites WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM raffle_views WHERE user_id = :u").param("u", e.userId()).update();
	}

	@Override
	public List<AdminMetric> metrics() {
		return jdbc.sql("""
				SELECT count(*), min(ends_at) FROM raffles
				WHERE published AND drawn_at IS NULL AND NOT auto_draw AND ends_at <= now()
				""")
			.query((rs, n) -> new AdminMetric("rafflesToDraw", Group.ATTENTION, rs.getLong(1), "redeem", "/admin/raffles",
					"notification.broadcast", 17, rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant()))
			.list();
	}

}
