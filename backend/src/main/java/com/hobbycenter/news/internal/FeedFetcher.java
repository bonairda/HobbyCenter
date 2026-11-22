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
 * privadas o de enlace local para que una fuente no sirva para sondear la red interna.
 */
@Component
class FeedFetcher {

	static final class FetchException extends RuntimeException {

		FetchException(String message) {
			super(message);
		}

	}

	private static final int MAX_REDIRECTS = 3;

	private final NewsProperties props;

	private final HttpClient http;

	FeedFetcher(NewsProperties props) {
		this.props = props;
		this.http = HttpClient.newBuilder()
			.connectTimeout(props.timeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	byte[] fetch(String url) {
		URI uri = URI.create(url);
		for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
			check(uri);
			HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(props.timeout())
				.header("User-Agent", "HobbyCenter/1.0 (news reader)")
				.header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
				.GET()
				.build();
			HttpResponse<InputStream> response;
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
			int status = response.statusCode();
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
			return read(response.body());
		}
		throw new FetchException("Too many redirects");
	}

	private byte[] read(InputStream in) {
		try (in) {
			byte[] body = in.readNBytes(props.maxBytes() + 1);
			if (body.length > props.maxBytes()) {
				throw new FetchException("Feed larger than " + props.maxBytes() + " bytes");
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
				if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
						|| a.isMulticastAddress() || uniqueLocal(a)) {
					throw new FetchException("Private or local addresses are not allowed");
				}
			}
		}
		catch (UnknownHostException ex) {
			throw new FetchException("Unknown host");
		}
	}

	/** IPv6 fc00::/7 (no lo cubre isSiteLocalAddress). */
	private static boolean uniqueLocal(InetAddress a) {
		byte[] b = a.getAddress();
		return b.length == 16 && (b[0] & 0xfe) == 0xfc;
	}

}
