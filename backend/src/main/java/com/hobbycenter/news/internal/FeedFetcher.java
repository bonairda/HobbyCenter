package com.hobbycenter.news.internal;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.springframework.stereotype.Component;

/**
 * Descarga feeds con límites de tiempo y tamaño. Sigue hasta 3 redirecciones a mano para
 * comprobar cada destino: salvo que se permita (desarrollo), rechaza direcciones locales,
 * privadas o de enlace local para que una fuente no sirva para sondear la red interna; durante
 * la descarga, {@link PublicOnlyResolverProvider} impide además que el DNS devuelva una
 * dirección interna al conectar. Envía ETag y Last-Modified para no descargar un feed sin cambios.
 */
@Component
class FeedFetcher {

	static final class FetchException extends RuntimeException {

		FetchException(String message) {
			super(message);
		}

	}

	private static final int MAX_REDIRECTS = 3;

	private static final int HEAD_BYTES = 256 * 1024;

	private final NewsProperties props;

	private final HttpClient http;

	FeedFetcher(NewsProperties props) {
		this.props = props;
		this.http = HttpClient.newBuilder()
			.connectTimeout(props.timeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	/** Resultado de una descarga condicional: {@code body} null si no ha cambiado (304). */
	record Fetched(byte[] body, String etag, String lastModified) {

		boolean notModified() {
			return body == null;
		}

	}

	byte[] fetch(String url) {
		return fetch(url, null, null).body();
	}

	/** El principio de una página, donde va su cabecera; lo demás no se descarga. */
	String pageHead(String url) {
		return new String(fetch(url, null, null, true).body(), java.nio.charset.StandardCharsets.UTF_8);
	}

	Fetched fetch(String url, String etag, String lastModified) {
		return fetch(url, etag, lastModified, false);
	}

	private Fetched fetch(String url, String etag, String lastModified, boolean headOnly) {
		URI uri = URI.create(url);
		for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
			check(uri);
			HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
				.timeout(props.timeout())
				.header("User-Agent", "HobbyCenter/1.0 (news reader)")
				.header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
				.GET();
			if (hop == 0 && etag != null) {
				builder.header("If-None-Match", etag);
			}
			if (hop == 0 && lastModified != null) {
				builder.header("If-Modified-Since", lastModified);
			}
			HttpRequest request = builder.build();
			HttpResponse<InputStream> response;
			String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
			boolean guard = !props.allowPrivateAddresses();
			if (guard) {
				PublicOnlyResolverProvider.GUARDED.add(host);
			}
			try {
				response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
			}
			catch (IOException ex) {
				throw new FetchException("Connection failed: " + ex.getClass().getSimpleName());
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new FetchException("Interrupted");
			}
			finally {
				if (guard) {
					PublicOnlyResolverProvider.GUARDED.remove(host);
				}
			}
			int status = response.statusCode();
			if (status == 304) {
				close(response);
				return new Fetched(null, etag, lastModified);
			}
			if (status >= 300 && status < 400) {
				close(response);
				String location = response.headers().firstValue("Location").orElse(null);
				if (location == null) {
					throw new FetchException("HTTP " + status + " without Location");
				}
				uri = uri.resolve(location);
				continue;
			}
			if (status != 200) {
				close(response);
				throw new FetchException("HTTP " + status);
			}
			String newEtag = response.headers().firstValue("ETag").map(v -> v.length() > 300 ? null : v).orElse(null);
			String newModified = response.headers()
				.firstValue("Last-Modified")
				.map(v -> v.length() > 100 ? null : v)
				.orElse(null);
			return new Fetched(headOnly ? readStart(response.body()) : read(response.body(), props.maxBytes()), newEtag,
					newModified);
		}
		throw new FetchException("Too many redirects");
	}

	private static byte[] readStart(InputStream in) {
		try (in) {
			return in.readNBytes(HEAD_BYTES);
		}
		catch (IOException ex) {
			throw new FetchException("Read failed: " + ex.getClass().getSimpleName());
		}
	}

	static byte[] read(InputStream in, int maxBytes) {
		try (in) {
			byte[] body = in.readNBytes(maxBytes + 1);
			if (body.length > 2 && body[0] == (byte) 0x1f && body[1] == (byte) 0x8b) {
				// Hay webs que lo mandan comprimido sin que se les pida (Vandal). El tope vale descomprimido
				try (InputStream plain = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(body))) {
					body = plain.readNBytes(maxBytes + 1);
				}
			}
			if (body.length > maxBytes) {
				throw new FetchException("Feed larger than " + maxBytes + " bytes");
			}
			return body;
		}
		catch (IOException ex) {
			throw new FetchException("Read failed: " + ex.getClass().getSimpleName());
		}
	}

	private static void close(HttpResponse<InputStream> response) {
		try {
			response.body().close();
		}
		catch (IOException ignored) {
			// nada que hacer
		}
	}

	/** Solo http(s) y, salvo que se permita, hosts públicos. */
	void check(URI uri) {
		String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
		if (!scheme.equals("http") && !scheme.equals("https") || uri.getHost() == null) {
			throw new FetchException("Only http(s) URLs are allowed");
		}
		if (props.allowPrivateAddresses()) {
			return;
		}
		try {
			for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
				if (PublicOnlyResolverProvider.isPrivate(a)) {
					throw new FetchException("Private or local addresses are not allowed");
				}
			}
		}
		catch (UnknownHostException ex) {
			throw new FetchException("Unknown host");
		}
	}

}
