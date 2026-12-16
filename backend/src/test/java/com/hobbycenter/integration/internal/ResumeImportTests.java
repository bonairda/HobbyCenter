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
	JdbcClient jdbc;

	@Test
	void resumesWhatWasCutButNotWhatWillNotWork() {
		jdbc.sql("UPDATE integrations SET active = true WHERE code = 'ANILIST'").update();
		Integration anilist = integrations.findByCode("ANILIST").orElseThrow();
		assertThat(resume(anilist, "{\"all\": true}", "{}", 2)).as("recién cortada").isFalse();
		assertThat(resume(anilist, "{\"all\": true}", "{\"credentialsRejected\": true}", 10)).as("credenciales").isFalse();
		assertThat(resume(anilist, "{\"all\": true, \"resumes\": 5}", "{}", 60)).as("no avanza").isFalse();
		assertThat(resume(anilist, "{\"all\": true, \"resumes\": 5}", "{\"created\": 40}", 10)).as("avanzaba").isTrue();
		assertThat(jdbc.sql("""
				SELECT params ->> 'all' || (params ->> 'resumes') FROM integration_jobs
				WHERE integration_id = :i ORDER BY created_at DESC LIMIT 1
				""").param("i", anilist.getId()).query(String.class).single()).isEqualTo("true1");
	}

	private boolean resume(Integration integration, String params, String stats, int minutesAgo) {
		jdbc.sql("DELETE FROM integration_jobs WHERE integration_id = :i").param("i", integration.getId()).update();
		jdbc.sql("""
				INSERT INTO integration_jobs (id, integration_id, type, status, params, stats, created_at, heartbeat_at, finished_at)
				VALUES (:id, :i, 'FULL', 'FAILED', CAST(:p AS jsonb), CAST(:s AS jsonb), now() - interval '2 hours', now(),
				        now() - make_interval(mins => :m))
				""")
			.param("id", UUID.randomUUID())
			.param("i", integration.getId())
			.param("p", params)
			.param("s", stats)
			.param("m", minutesAgo)
			.update();
		return service.resumeInterrupted(integration);
	}

}
