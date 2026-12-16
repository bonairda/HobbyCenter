package com.hobbycenter.integration.internal;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.shared.xml.SafeXml;

import tools.jackson.databind.json.JsonMapper;

/**
 * Diario de Letterboxd por su canal RSS público, que trae solo lo último, con su número de TMDB.
 * Para el diario entero está la exportación en fichero (ADR-105).
 */
@Component
class LetterboxdReader implements MemberListReader {

	private final ConnectorHttp http;

	LetterboxdReader(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Letterboxd", props.letterboxd(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return "LETTERBOXD";
	}

	@Override
	public String name() {
		return "Letterboxd";
	}

	@Override
	public String catalog() {
		return TmdbConnector.CODE;
	}

	@Override
	public List<Entry> read(String username, String key) {
		String xml = http.getText("/" + ConnectorHttp.encode(username.toLowerCase(Locale.ROOT)) + "/rss/", Map.of());
		if (xml == null) {
			throw new ListNotFound();
		}
		NodeList items;
		try {
			items = SafeXml.parse(xml).getElementsByTagName("item");
		}
		catch (IllegalArgumentException ex) {
			throw new ConnectorException("Letterboxd did not return a feed", ex);
		}
		List<Entry> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < items.getLength(); i++) {
			Element e = (Element) items.item(i);
			String title = SafeXml.text(e, "letterboxd:filmTitle");
			// El canal también trae las listas que publica la persona
			if (title.isEmpty()) {
				continue;
			}
			String movie = SafeXml.text(e, "tmdb:movieId");
			String series = SafeXml.text(e, "tmdb:tvId");
			String id = !movie.isEmpty() ? "movie:" + movie : !series.isEmpty() ? "tv:" + series : null;
			// Vista varias veces: vale la última, que va primero
			if (seen.add(id == null ? title : id)) {
				out.add(new Entry(movie.isEmpty() && !series.isEmpty(), id, title, "COMPLETED",
						rating(SafeXml.text(e, "letterboxd:memberRating")), null, null,
						ConnectorHttp.day(SafeXml.text(e, "letterboxd:watchedDate")), null));
			}
		}
		return out;
	}

	/** De media a cinco estrellas → de 1 a 10. */
	private static Integer rating(String stars) {
		if (!stars.matches("\\d(\\.\\d+)?")) {
			return null;
		}
		return Math.clamp(new BigDecimal(stars).multiply(BigDecimal.TWO).intValue(), 1, 10);
	}

}
