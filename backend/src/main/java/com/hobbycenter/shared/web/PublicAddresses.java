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
		// Red compartida (100.64.0.0/10): la de Tailscale, donde vive el servidor de casa (ADR-207)
		boolean shared = b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;
		// 0.0.0.0/8, y las IPv4 metidas en una IPv6 (64:ff9b::/96)
		boolean zero = b.length == 4 && b[0] == 0;
		boolean nat64 = b.length == 16 && b[0] == 0 && b[1] == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b;
		return shared || zero || nat64 || a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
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
