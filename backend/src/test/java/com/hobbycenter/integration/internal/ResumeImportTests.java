package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import com.hobbycenter.IntegrationTest;

/** Una importación que se cortó se reanuda sola (ADR-136). El proveedor, aquí, no responde nunca. */
@IntegrationTest
@TestPropertySource(properties = { "hobbycenter.integration.anilist.api-url=http://127.0.0.1:1",
		"hobbycenter.integration.anilist.min-interval=0ms" })
class ResumeImportTests {

	@Autowired
	IntegrationService service;

	@Autowired
	IntegrationRepository integrations;

	@Autowired
	IntegrationScheduler scheduler;

	@Autowired
	JdbcClient jdbc;

	@Test
	void resumesWhatWasCutButNotWhatWillNotWork() {
		jdbc.sql("UPDATE integrations SET active = true WHERE code = 'ANILIST'").update();
		Integration anilist = integrations.findByCode("ANILIST").orElseThrow();
		assertThat(resume(anilist, "{\"all\": true}", "{}", 2)).as("recién cortada").isFalse();
		assertThat(resume(anilist, "{\"all\": true}", "{\"credentialsRejected\": true}", 10)).as("credenciales").isFalse();
		assertThat(resume(anilist, "{\"all\": true, \"resumes\": 5}", "{}", 60)).as("no avanza").isFalse();
		assertThat(resume(anilist, "{\"all\": true, \"resumes\": 5}", "{}", 60, false)).as("cortada en la cola").isTrue();
		assertThat(resume(anilist, "{\"all\": true, \"resumes\": 5}", "{\"created\": 40}", 10)).as("avanzaba").isTrue();
		assertThat(jdbc.sql("""
				SELECT params ->> 'all' || (params ->> 'resumes') FROM integration_jobs
				WHERE integration_id = :i ORDER BY created_at DESC LIMIT 1
				""").param("i", anilist.getId()).query(String.class).single()).isEqualTo("true1");
	}

	/** Lo que una migración pide volver a traer empieza solo, y no en cada vuelta (ADR-174). */
	@Test
	void refreshesWhatAMigrationCleared() {
		jdbc.sql("UPDATE integrations SET active = true, last_sync_at = NULL WHERE code = 'ANILIST'").update();
		Integration anilist = integrations.findByCode("ANILIST").orElseThrow();
		jdbc.sql("DELETE FROM integration_jobs WHERE integration_id = :i").param("i", anilist.getId()).update();
		scheduler.tick();
		assertThat(incrementals(anilist)).as("nada pendiente").isZero();
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, 'Pendiente', :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = :type
				""").param("id", item).param("slug", "pendiente-" + item).param("type", anilist.getTargetContentTypeId()).update();
		jdbc.sql("INSERT INTO external_references (id, item_id, integration_id, external_id) VALUES (:id, :item, :i, '21')")
			.param("id", UUID.randomUUID())
			.param("item", item)
			.param("i", anilist.getId())
			.update();
		scheduler.tick();
		scheduler.tick();
		assertThat(incrementals(anilist)).isEqualTo(1);
		jdbc.sql("DELETE FROM external_references WHERE item_id = :id").param("id", item).update();
	}

	/** Volver a traer todo se acaba aunque se corte, pero si se detiene no vuelve solo (ADR-279). */
	@Test
	void bringingEverythingAgainStopsWhenAsked() {
		java.time.Instant before = java.time.Instant.parse("2026-12-01T10:00:00Z");
		jdbc.sql("UPDATE integrations SET active = true, last_sync_at = :b WHERE code = 'SCRYFALL'")
			.param("b", java.sql.Timestamp.from(before))
			.update();
		Integration scryfall = integrations.findByCode("SCRYFALL").orElseThrow();
		jdbc.sql("DELETE FROM integration_jobs WHERE integration_id = :i").param("i", scryfall.getId()).update();
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, 'Otra vez', :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = :type
				""").param("id", item).param("slug", "otra-vez-" + item).param("type", scryfall.getTargetContentTypeId()).update();
		jdbc.sql("INSERT INTO external_references (id, item_id, integration_id, external_id, checksum) VALUES (:id, :item, :i, 'x', 'huella')")
			.param("id", UUID.randomUUID())
			.param("item", item)
			.param("i", scryfall.getId())
			.update();
		try {
			IntegrationJob job = service.startJob("SCRYFALL", IntegrationJob.Type.INCREMENTAL, null, true, null);
			assertThat(service.pendingRefresh(scryfall)).isEqualTo(1);
			// Se detiene, esté como esté
			jdbc.sql("UPDATE integration_jobs SET status = 'QUEUED', cancel_requested = true WHERE id = :id")
				.param("id", job.getId())
				.update();
			service.run(job.getId());
			assertThat(integrations.findByCode("SCRYFALL").orElseThrow().getLastSyncAt()).isEqualTo(before);
		}
		finally {
			jdbc.sql("DELETE FROM external_references WHERE item_id = :id").param("id", item).update();
			jdbc.sql("UPDATE integrations SET active = false, last_sync_at = NULL WHERE code = 'SCRYFALL'").update();
		}
	}

	private int incrementals(Integration integration) {
		return jdbc.sql("SELECT count(*) FROM integration_jobs WHERE integration_id = :i AND type = 'INCREMENTAL'")
			.param("i", integration.getId())
			.query(Integer.class)
			.single();
	}

	private boolean resume(Integration integration, String params, String stats, int minutesAgo) {
		return resume(integration, params, stats, minutesAgo, true);
	}

	private boolean resume(Integration integration, String params, String stats, int minutesAgo, boolean started) {
		jdbc.sql("DELETE FROM integration_jobs WHERE integration_id = :i").param("i", integration.getId()).update();
		jdbc.sql("""
				INSERT INTO integration_jobs (id, integration_id, type, status, params, stats, created_at, started_at, heartbeat_at, finished_at)
				VALUES (:id, :i, 'FULL', 'FAILED', CAST(:p AS jsonb), CAST(:s AS jsonb), now() - interval '2 hours',
				        CASE WHEN :started THEN now() - interval '2 hours' END, now(),
				        now() - make_interval(mins => :m))
				""")
			.param("id", UUID.randomUUID())
			.param("i", integration.getId())
			.param("p", params)
			.param("s", stats)
			.param("m", minutesAgo)
			.param("started", started)
			.update();
		return service.resumeInterrupted(integration);
	}

}
