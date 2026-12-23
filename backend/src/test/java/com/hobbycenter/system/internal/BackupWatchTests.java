package com.hobbycenter.system.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import com.hobbycenter.IntegrationTest;
import com.hobbycenter.system.SystemEvents.BackupLate;

/** Aviso de copias de seguridad atrasadas (ADR-252). */
@IntegrationTest
@RecordApplicationEvents
class BackupWatchTests {

	@Autowired
	BackupWatch watch;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	@AfterEach
	void clean() {
		jdbc.sql("DELETE FROM backup_runs").update();
	}

	@Test
	void warnsOnceAtTheSecondLateCheck() {
		finished("DATABASE", 30);
		finished("FILES", 1);

		watch.checkNow();
		assertThat(events.stream(BackupLate.class)).isEmpty();
		watch.checkNow();
		watch.checkNow();

		assertThat(events.stream(BackupLate.class)).containsExactly(new BackupLate("DATABASE"));
		assertThat(watch.metrics()).singleElement().satisfies(m -> assertThat(m.value()).isEqualTo(1));
	}

	@Test
	void withoutBackupsThereIsNothingToWatch() {
		watch.checkNow();
		watch.checkNow();

		assertThat(events.stream(BackupLate.class)).isEmpty();
		assertThat(watch.metrics()).isEmpty();
	}

	private void finished(String kind, int hoursAgo) {
		jdbc.sql("INSERT INTO backup_runs (kind, finished_at) VALUES (:k, now() - make_interval(hours => :h))")
			.param("k", kind)
			.param("h", hoursAgo)
			.update();
	}

}
