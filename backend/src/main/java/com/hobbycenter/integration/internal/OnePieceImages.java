package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.text.Normalizer;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.databind.JsonNode;

/**
 * Fotos de TCGplayer para las cartas de One Piece que OPTCG API deja sin la suya (ADR-356): a algunas
 * versiones (manga, SP, arte alternativo…) les pone la de la carta normal, y a muchas promos, ninguna. Las dos fuentes
 * llaman igual a cada versión, así que se emparejan por colección, número y nombre; con dudas, no se empareja.
 */
class OnePieceImages {

	private static final Logger log = LoggerFactory.getLogger(OnePieceImages.class);

	private static final int CATEGORY = 68;

	/** La colección de promos de TCGplayer. */
	private static final String PROMO_CODE = "OPPR";

	private final ConnectorHttp http;

	/** Lo último que se supo de cada colección, por si la web no contesta. */
	private final Map<String, Map<String, String>> known = new HashMap<>();

	OnePieceImages(ConnectorHttp http) {
		this.http = http;
	}

	/**
	 * @param setCodes colecciones que hacen falta («OP18» o {@link OptcgConnector#PROMOS})
	 * @return por colección, la foto de cada {@link #key}
	 */
	Map<String, Map<String, String>> load(Collection<String> setCodes) {
		if (!setCodes.isEmpty()) {
			try {
				for (JsonNode g : results("/groups")) {
					String code = text(g.path("abbreviation")).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
					code = code.equals(PROMO_CODE) ? OptcgConnector.PROMOS : code;
					if (setCodes.contains(code)) {
						known.put(code, photos(results("/" + g.path("groupId").asInt() + "/products")));
					}
				}
			}
			catch (CatalogConnector.ConnectorException ex) {
				log.warn("Sin las fotos de TCGplayer para One Piece: {}", ex.getMessage());
			}
		}
		return Map.copyOf(known);
	}

	private Iterable<JsonNode> results(String path) {
		JsonNode all = http.get("/" + CATEGORY + path, Map.of());
		if (all == null) {
			throw new CatalogConnector.ConnectorException("TCGCSV did not answer " + path, false);
		}
		return all.path("results");
	}

	private static Map<String, String> photos(Iterable<JsonNode> products) {
		Map<String, String> out = new HashMap<>();
		Set<String> twice = new HashSet<>();
		for (JsonNode p : products) {
			String number = null;
			for (JsonNode d : p.path("extendedData")) {
				if (text(d.path("name")).equals("Number")) {
					number = text(d.path("value"));
				}
			}
			if (number == null || p.path("imageCount").asInt(0) == 0) {
				continue;
			}
			String key = key(number, text(p.path("name")));
			String url = "https://tcgplayer-cdn.tcgplayer.com/product/" + p.path("productId").asInt() + "_in_1000x1000.jpg";
			if (out.putIfAbsent(key, url) != null) {
				twice.add(key);
			}
		}
		out.keySet().removeAll(twice);
		return out;
	}

	/** Número y nombre sin el número que a veces repiten, ni signos. */
	static String key(String number, String name) {
		return number.toUpperCase(Locale.ROOT).strip() + "|" + Normalizer.normalize(OptcgConnector.name(name), Normalizer.Form.NFD)
			.replaceAll("\\p{M}+", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "");
	}

}
