package com.hobbycenter.shared.pricing;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Cambio de monedas (ADR-206): el de referencia del Banco Central Europeo, gratis y sin clave. Una petición
 * al día para todo el mundo; sin él, los precios en otra moneda no se convierten.
 */
@Component
public class ExchangeRates {

	/** Las que se pueden elegir. */
	public static final List<String> CURRENCIES = List.of("EUR", "USD", "GBP", "JPY", "CHF", "CAD", "AUD", "MXN", "BRL",
			"PLN", "SEK", "NOK", "DKK", "CZK");

	private static final Logger log = LoggerFactory.getLogger(ExchangeRates.class);

	private static final Pattern RATE = Pattern.compile("currency=['\"]([A-Z]{3})['\"]\\s+rate=['\"]([0-9.]{1,16})['\"]");

	private static final Duration FRESH = Duration.ofHours(20);

	private final JdbcClient jdbc;

	private final Clock clock;

	private final String url;

	ExchangeRates(JdbcClient jdbc, Clock clock,
			@Value("${hobbycenter.exchange-rates.url:https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml}") String url) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.url = url;
	}

	/** {@code cents} en otra moneda; null si no se sabe el cambio. */
	public Long convert(Long cents, String from, String to) {
		Double rate = cents == null || from == null ? null : rate(from, to);
		return rate == null ? null : (Long) Math.round(cents * rate);
	}

	/** Por cuánto se multiplica para pasar de una a otra; null si no se sabe. */
	public Double rate(String from, String to) {
		if (from.equals(to)) {
			return 1d;
		}
		Map<String, Double> r = jdbc.sql("SELECT currency, per_euro FROM exchange_rates WHERE currency IN (:c)")
			.param("c", List.of(from, to))
			.query((rs, n) -> Map.entry(rs.getString(1), rs.getDouble(2)))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, HashMap::new));
		r.put("EUR", 1d);
		return r.containsKey(from) && r.containsKey(to) ? (Double) (r.get(to) / r.get(from)) : null;
	}

	@Scheduled(cron = "${hobbycenter.exchange-rates.cron:0 20 * * * *}", zone = "UTC")
	void tick() {
		if (url.isBlank()) {
			return;
		}
		try {
			ClusterLock.exclusively("shared.exchange-rates", Duration.ofMinutes(5), this::refresh);
		}
		catch (RuntimeException ex) {
			log.warn("Exchange rates not updated: {}", ex.toString());
		}
	}

	void refresh() {
		boolean fresh = jdbc.sql("SELECT count(*) FROM exchange_rates WHERE fetched_at > :t")
			.param("t", java.sql.Timestamp.from(clock.instant().minus(FRESH)))
			.query(Long.class)
			.single() > 0;
		if (!fresh) {
			save(parse(download()));
		}
	}

	private String download() {
		try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
			HttpResponse<String> r = http.send(
					HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).build(),
					HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200) {
				throw new IllegalStateException("HTTP " + r.statusCode());
			}
			return r.body();
		}
		catch (java.io.IOException ex) {
			throw new IllegalStateException(ex.toString());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted");
		}
	}

	static Map<String, Double> parse(String xml) {
		Map<String, Double> out = new HashMap<>();
		for (Matcher m = RATE.matcher(xml); m.find();) {
			double rate = Double.parseDouble(m.group(2));
			if (CURRENCIES.contains(m.group(1)) && rate > 0) {
				out.put(m.group(1), rate);
			}
		}
		return out;
	}

	void save(Map<String, Double> rates) {
		Instant now = clock.instant();
		rates.forEach((c, rate) -> jdbc.sql("""
				INSERT INTO exchange_rates (currency, per_euro, fetched_at) VALUES (:c, :r, :t)
				ON CONFLICT (currency) DO UPDATE SET per_euro = :r, fetched_at = :t
				""").param("c", c).param("r", rate).param("t", java.sql.Timestamp.from(now)).update());
	}

}
