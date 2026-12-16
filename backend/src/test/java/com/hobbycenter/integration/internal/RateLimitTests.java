package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.integration.internal.IntegrationProperties.Provider;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Un proveedor que pide esperar (429): se espera y se sigue, sin dar la importación por fallida (ADR-136). */
class RateLimitTests {

	private HttpServer server;

	private final AtomicInteger limited = new AtomicInteger();

	private volatile String retryAfter = "1";

	private ConnectorHttp http;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			boolean wait = limited.getAndDecrement() > 0;
			ex.getResponseHeaders().add("X-RateLimit-Limit", "200");
			if (wait) {
				ex.getResponseHeaders().add("Retry-After", retryAfter);
			}
			byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(wait ? 429 : 200, body.length);
			ex.getResponseBody().write(body);
			ex.close();
		});
		server.start();
		Provider provider = new Provider("http://127.0.0.1:" + server.getAddress().getPort(), "", Duration.ZERO,
				Duration.ofSeconds(5));
		http = new ConnectorHttp("Test", provider, "test", JsonMapper.builder().build(), Clock.systemUTC());
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void aJobWaitsAndCarriesOn() {
		limited.set(2);
		List<java.time.Instant> waits = new ArrayList<>();
		ConnectorHttp.patiently(waits::add, () -> assertThat(http.get("/x", Map.of()).path("ok").asBoolean()).isTrue());
		assertThat(waits).hasSize(2);
	}

	@Test
	void aJobCanBeStoppedWhileWaiting() {
		limited.set(1);
		retryAfter = "600";
		assertThatThrownBy(() -> ConnectorHttp.patiently(until -> {
			throw new IllegalStateException("stop");
		}, () -> http.get("/x", Map.of()))).hasMessage("stop");
	}

	@Test
	void somebodyWaitingOnScreenIsNotKeptForMinutes() {
		limited.set(1);
		retryAfter = "600";
		assertThatThrownBy(() -> http.get("/x", Map.of())).isInstanceOfSatisfying(ConnectorException.class,
				ex -> assertThat(ex.status()).isEqualTo(429));
	}

	@Test
	void goesAtThePaceTheProviderAnnounces() {
		http.followingMinuteLimit();
		http.get("/x", Map.of());
		long start = System.nanoTime();
		http.get("/x", Map.of());
		// 200 por minuto: una cada 300 ms
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThan(Duration.ofMillis(200));
	}

}
