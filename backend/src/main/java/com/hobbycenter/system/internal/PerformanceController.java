package com.hobbycenter.system.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import io.swagger.v3.oas.annotations.media.Schema;

/** Cómo va el servidor (/admin/performance, ADR-202): tiempos de cada dirección de la API y conexiones. */
@RestController
@RequestMapping("/api/v1")
class PerformanceController {

	private final MeterRegistry meters;

	private final JdbcClient jdbc;

	PerformanceController(MeterRegistry meters, JdbcClient jdbc) {
		this.meters = meters;
		this.jdbc = jdbc;
	}

	/**
	 * @param p95Ms el 95 % de las últimas tardó esto o menos
	 * @param errors respuestas 5xx: fallos del servidor
	 * @param rejected respuestas 4xx: lo pedido no valía o no se podía
	 */
	record EndpointTimeView(@Schema(requiredMode = REQUIRED) String method, @Schema(requiredMode = REQUIRED) String path,
			@Schema(requiredMode = REQUIRED) long count, @Schema(requiredMode = REQUIRED) double averageMs,
			@Schema(requiredMode = REQUIRED) double p95Ms, @Schema(requiredMode = REQUIRED) double maxMs,
			@Schema(requiredMode = REQUIRED) long errors, @Schema(requiredMode = REQUIRED) long rejected) {
	}

	/**
	 * Lo medido por este servidor desde que arrancó.
	 * @param liveConnections pestañas y móviles con los avisos en directo abiertos
	 * @param pendingEvents avisos internos (auditoría, notificaciones…) sin entregar desde hace más de un minuto
	 */
	record PerformanceView(@Schema(requiredMode = REQUIRED) Instant since, @Schema(requiredMode = REQUIRED) long requests,
			@Schema(requiredMode = REQUIRED) double averageMs, @Schema(requiredMode = REQUIRED) long errors,
			@Schema(requiredMode = REQUIRED) int liveConnections, @Schema(requiredMode = REQUIRED) int databaseActive,
			@Schema(requiredMode = REQUIRED) int databaseMax, @Schema(requiredMode = REQUIRED) int databaseWaiting,
			@Schema(requiredMode = REQUIRED) long pendingEvents,
			@Schema(requiredMode = REQUIRED) List<EndpointTimeView> endpoints) {
	}

	private static final class Sum {

		long count;

		double total;

		double p95;

		double max;

		long errors;

		long rejected;

	}

	@GetMapping("/admin/performance")
	@PreAuthorize("hasAuthority('audit.read')")
	PerformanceView getPerformance() {
		Map<List<String>, Sum> byEndpoint = new HashMap<>();
		for (Timer t : meters.find("http.server.requests").timers()) {
			String path = t.getId().getTag("uri");
			// Los avisos en directo duran lo que la pestaña: su tiempo no dice nada
			if (path == null || !path.startsWith("/api/") || path.endsWith("/stream")) {
				continue;
			}
			HistogramSnapshot s = t.takeSnapshot();
			Sum sum = byEndpoint.computeIfAbsent(List.of(String.valueOf(t.getId().getTag("method")), path), k -> new Sum());
			sum.count += s.count();
			sum.total += s.total(TimeUnit.MILLISECONDS);
			sum.max = Math.max(sum.max, s.max(TimeUnit.MILLISECONDS));
			for (ValueAtPercentile p : s.percentileValues()) {
				sum.p95 = Math.max(sum.p95, p.value(TimeUnit.MILLISECONDS));
			}
			String status = String.valueOf(t.getId().getTag("status"));
			sum.errors += status.startsWith("5") ? s.count() : 0;
			sum.rejected += status.startsWith("4") ? s.count() : 0;
		}
		List<EndpointTimeView> endpoints = new ArrayList<>();
		byEndpoint.forEach((k, s) -> {
			if (s.count > 0) {
				endpoints.add(new EndpointTimeView(k.get(0), k.get(1), s.count, s.total / s.count, s.p95, s.max, s.errors,
						s.rejected));
			}
		});
		endpoints.sort(Comparator.comparingDouble(EndpointTimeView::averageMs).reversed());
		long requests = endpoints.stream().mapToLong(EndpointTimeView::count).sum();
		double total = byEndpoint.values().stream().mapToDouble(s -> s.total).sum();
		return new PerformanceView(Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()), requests,
				requests == 0 ? 0 : total / requests, endpoints.stream().mapToLong(EndpointTimeView::errors).sum(),
				gauge("hobbycenter.live.connections"), gauge("hikaricp.connections.active"), gauge("hikaricp.connections.max"),
				gauge("hikaricp.connections.pending"),
				jdbc.sql("""
						SELECT count(*) FROM event_publication
						WHERE completion_date IS NULL AND publication_date < now() - interval '1 minute'""")
					.query(Long.class)
					.single(),
				endpoints);
	}

	private int gauge(String name) {
		var gauge = meters.find(name).gauge();
		return gauge == null || Double.isNaN(gauge.value()) ? 0 : (int) gauge.value();
	}

}
