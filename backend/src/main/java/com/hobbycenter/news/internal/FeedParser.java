package com.hobbycenter.news.internal;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Lee feeds RSS 2.0, RSS 1.0 (RDF) y Atom sin depender de librerías externas. El parser
 * XML no resuelve entidades externas ni DTD (XXE). Los textos se devuelven sin HTML.
 */
final class FeedParser {

	/** Entrada de un feed; {@code publishedAt} null si no trae fecha legible. */
	record FeedEntry(String externalId, String title, String summary, String url, String imageUrl,
			Instant publishedAt) {
	}

	static final class InvalidFeedException extends RuntimeException {

		InvalidFeedException(String message) {
			super(message);
		}

	}

	private static final Pattern TAGS = Pattern.compile("<[^>]*>");

	private static final Pattern IMG = Pattern.compile("<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern META = Pattern.compile("<meta\\s[^>]*>", Pattern.CASE_INSENSITIVE);

	private static final Pattern SHARE_IMAGE = Pattern
		.compile("(?:property|name)\\s*=\\s*[\"'](?:og:image|twitter:image)[\"']", Pattern.CASE_INSENSITIVE);

	private static final Pattern CONTENT = Pattern.compile("\\scontent\\s*=\\s*([\"'])(.*?)\\1",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

	private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]+);");

	private FeedParser() {
	}

	static List<FeedEntry> parse(byte[] xml, int maxEntries) {
		Document doc = document(xml);
		Element root = doc.getDocumentElement();
		String name = root.getLocalName() == null ? root.getNodeName() : root.getLocalName();
		boolean atom = name.equals("feed");
		if (!atom && !name.equals("rss") && !name.equals("RDF")) {
			throw new InvalidFeedException("Not an RSS or Atom feed (root element: " + name + ")");
		}
		List<FeedEntry> entries = new ArrayList<>();
		for (Element e : descendants(root, atom ? "entry" : "item")) {
			if (entries.size() >= maxEntries) {
				break;
			}
			FeedEntry entry = atom ? atomEntry(e) : rssEntry(e);
			if (entry != null) {
				entries.add(entry);
			}
		}
		return entries;
	}

	private static FeedEntry rssEntry(Element item) {
		String title = plain(text(item, "title"));
		String url = httpUrl(text(item, "link"));
		String guid = text(item, "guid");
		if (url == null && guid != null && "true".equalsIgnoreCase(attr(child(item, "guid"), "isPermaLink", "true"))) {
			url = httpUrl(guid);
		}
		if (url == null) {
			url = httpUrl(attr(item, "about", null));
		}
		if (title == null || url == null) {
			return null;
		}
		String html = first(text(item, "encoded"), text(item, "description"));
		String description = text(item, "description");
		Instant date = first(date(text(item, "pubDate")), date(text(item, "date")));
		return new FeedEntry(id(guid, url), title, plain(description != null ? description : html), url,
				image(item, html), date);
	}

	private static FeedEntry atomEntry(Element entry) {
		String title = plain(text(entry, "title"));
		String url = null;
		for (Element link : children(entry, "link")) {
			String rel = link.getAttribute("rel");
			if (rel.isEmpty() || rel.equals("alternate")) {
				url = httpUrl(link.getAttribute("href"));
				if (url != null) {
					break;
				}
			}
		}
		if (title == null || url == null) {
			return null;
		}
		String summary = text(entry, "summary");
		String content = text(entry, "content");
		Instant date = first(date(text(entry, "published")), date(text(entry, "updated")));
		return new FeedEntry(id(text(entry, "id"), url), title, plain(summary != null ? summary : content), url,
				image(entry, first(content, summary)), date);
	}

	/** Imagen: enclosure o media:content/thumbnail de tipo imagen, o la primera del HTML. */
	private static String image(Element e, String html) {
		for (Element enclosure : children(e, "enclosure")) {
			if (enclosure.getAttribute("type").startsWith("image/")) {
				String url = httpUrl(enclosure.getAttribute("url"));
				if (url != null) {
					return url;
				}
			}
		}
		for (Element media : descendants(e, "content")) {
			boolean image = media.getAttribute("medium").equals("image") || media.getAttribute("type").startsWith("image/");
			String url = image ? httpUrl(media.getAttribute("url")) : null;
			if (url != null) {
				return url;
			}
		}
		for (Element thumb : descendants(e, "thumbnail")) {
			// MyAnimeList pone la dirección dentro, no en el atributo
			String url = httpUrl(first(attr(thumb, "url", null), thumb.getTextContent()));
			if (url != null) {
				return url;
			}
		}
		if (html != null) {
			Matcher m = IMG.matcher(html);
			if (m.find()) {
				return httpUrl(unescape(m.group(1)));
			}
		}
		return null;
	}

	/** La imagen con la que una web enseña su artículo al compartirlo (og:image), o null. */
	static String pageImage(String html, String pageUrl) {
		Matcher tag = META.matcher(html);
		while (tag.find()) {
			if (SHARE_IMAGE.matcher(tag.group()).find()) {
				Matcher content = CONTENT.matcher(tag.group());
				if (content.find()) {
					try {
						return httpUrl(URI.create(pageUrl).resolve(unescape(content.group(2).trim())).toString());
					}
					catch (IllegalArgumentException ex) {
						return null;
					}
				}
			}
		}
		return null;
	}

	private static String id(String raw, String url) {
		String id = raw == null || raw.isBlank() ? url : raw.trim();
		return id.length() > 500 ? id.substring(0, 500) : id;
	}

	// --- Utilidades -------------------------------------------------------------------------

	private static Document document(byte[] xml) {
		try {
			DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
			f.setNamespaceAware(true);
			f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			f.setFeature("http://xml.org/sax/features/external-general-entities", false);
			f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			f.setXIncludeAware(false);
			f.setExpandEntityReferences(false);
			DocumentBuilder builder = f.newDocumentBuilder();
			builder.setErrorHandler(null);
			return builder.parse(new ByteArrayInputStream(xml));
		}
		catch (Exception ex) {
			throw new InvalidFeedException("Invalid XML: " + ex.getMessage());
		}
	}

	private static String local(Node n) {
		return n.getLocalName() == null ? n.getNodeName() : n.getLocalName();
	}

	private static List<Element> children(Element parent, String localName) {
		List<Element> out = new ArrayList<>();
		for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element el && local(el).equals(localName)) {
				out.add(el);
			}
		}
		return out;
	}

	private static List<Element> descendants(Element parent, String localName) {
		NodeList all = parent.getElementsByTagNameNS("*", localName);
		List<Element> out = new ArrayList<>();
		for (int i = 0; i < all.getLength(); i++) {
			out.add((Element) all.item(i));
		}
		return out;
	}

	private static Element child(Element parent, String localName) {
		List<Element> c = children(parent, localName);
		return c.isEmpty() ? null : c.getFirst();
	}

	private static String text(Element parent, String localName) {
		Element c = child(parent, localName);
		if (c == null) {
			return null;
		}
		String t = c.getTextContent();
		return t == null || t.isBlank() ? null : t.trim();
	}

	private static String attr(Element e, String localName, String fallback) {
		if (e == null) {
			return fallback;
		}
		var attrs = e.getAttributes();
		for (int i = 0; i < attrs.getLength(); i++) {
			if (local(attrs.item(i)).equals(localName)) {
				return attrs.item(i).getNodeValue();
			}
		}
		return fallback;
	}

	@SafeVarargs
	private static <T> T first(T... values) {
		for (T v : values) {
			if (v != null) {
				return v;
			}
		}
		return null;
	}

	/** URL absoluta http(s) o null. */
	static String httpUrl(String raw) {
		if (raw == null || raw.isBlank() || raw.length() > 1000) {
			return null;
		}
		try {
			URI uri = URI.create(raw.trim());
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null ? uri.toString() : null;
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	static Instant date(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim();
		try {
			return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
		}
		catch (DateTimeParseException ignored) {
			// probar ISO 8601 (Atom, dc:date)
		}
		try {
			return OffsetDateTime.parse(s).toInstant();
		}
		catch (DateTimeParseException ignored) {
			return null;
		}
	}

	/** Texto sin etiquetas HTML ni entidades, con los espacios normalizados. */
	static String plain(String html) {
		if (html == null) {
			return null;
		}
		String text = unescape(TAGS.matcher(html).replaceAll(" ")).replace('\u00a0', ' ').replaceAll("\\s+", " ").trim();
		return text.isEmpty() ? null : text;
	}

	private static String unescape(String s) {
		Matcher m = NUMERIC_ENTITY.matcher(s);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String rep;
			try {
				int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
				rep = Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : "";
			}
			catch (NumberFormatException ex) {
				rep = "";
			}
			m.appendReplacement(sb, Matcher.quoteReplacement(rep));
		}
		m.appendTail(sb);
		return sb.toString()
			.replace("&nbsp;", " ")
			.replace("&lt;", "<")
			.replace("&gt;", ">")
			.replace("&quot;", "\"")
			.replace("&apos;", "'")
			.replace("&amp;", "&");
	}

}
