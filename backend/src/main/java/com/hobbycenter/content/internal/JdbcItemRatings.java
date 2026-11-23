package com.hobbycenter.content.internal;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.content.ItemRatings;

@Component
class JdbcItemRatings implements ItemRatings {

	private final JdbcClient jdbc;

	JdbcItemRatings(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void update(UUID itemId, BigDecimal average, int count) {
		jdbc.sql("UPDATE items SET rating_avg = :avg, rating_count = :count WHERE id = :id")
			.param("avg", count == 0 ? null : average)
			.param("count", count)
			.param("id", itemId)
			.update();
	}

}
