package com.hobbycenter.shared.admin;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Ayuda para las tendencias: cuenta filas por día (UTC) y rellena los días vacíos. */
public final class DailyCounts {

	private DailyCounts() {
	}

	/**
	 * @param sql consulta con un parámetro {@code :from} que devuelve {@code day} (date) y
	 * {@code n} (count)
	 */
	public static List<Long> of(JdbcClient jdbc, String sql, LocalDate from) {
		Map<LocalDate, Long> byDay = new HashMap<>();
		jdbc.sql(sql)
			.param("from", java.sql.Timestamp.from(from.atStartOfDay(ZoneOffset.UTC).toInstant()))
			.query((rs, n) -> byDay.put(((Date) rs.getObject("day")).toLocalDate(), rs.getLong("n")))
			.list();
		List<Long> out = new ArrayList<>();
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
			out.add(byDay.getOrDefault(d, 0L));
		}
		return out;
	}

	/** Agrupa por día UTC una columna de fecha. */
	public static String day(String column) {
		return "CAST(" + column + " AT TIME ZONE 'UTC' AS date)";
	}

}
