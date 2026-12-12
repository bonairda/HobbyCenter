package com.hobbycenter.shared.web;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Direcciones a las que el servidor puede conectarse por una URL que configura alguien (fuentes,
 * noticias, proveedor de IA): solo públicas, para que no sirvan para llegar a la red interna
 * (SSRF). Una sola definición de «privada» para todos (ADR-112).
 */
public final class PublicAddresses {

	private PublicAddresses() {
	}

	/** Bucle local, red privada, enlace local, sin especificar, multidifusión o IPv6 local única (fc00::/7). */
	public static boolean isPrivate(InetAddress a) {
		byte[] b = a.getAddress();
		boolean uniqueLocal = b.length == 16 && (b[0] & 0xfe) == 0xfc;
		return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
				|| a.isMulticastAddress() || uniqueLocal;
	}

	/**
	 * Comprueba que el host de la URL solo resuelve a direcciones públicas.
	 * @throws IllegalArgumentException si no tiene host, no resuelve o alguna dirección es privada
	 */
	public static void requirePublicHost(String url) {
		String host;
		try {
			host = URI.create(url).getHost();
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Invalid URL");
		}
		if (host == null || host.isBlank()) {
			throw new IllegalArgumentException("The URL has no host");
		}
		try {
			for (InetAddress address : InetAddress.getAllByName(host)) {
				if (isPrivate(address)) {
					throw new IllegalArgumentException("Private addresses are not allowed: " + host);
				}
			}
		}
		catch (UnknownHostException ex) {
			throw new IllegalArgumentException("Unknown host " + host);
		}
	}

}
