package com.hobbycenter.news.internal;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Resolución DNS que, para los hosts que se están descargando como feeds, descarta las
 * direcciones privadas, locales o de enlace local. Así el cliente HTTP no puede conectar a
 * una dirección interna aunque el DNS cambie entre la comprobación y la conexión
 * (DNS rebinding). Para el resto de hosts delega en el resolvedor del sistema. Se registra
 * en {@code META-INF/services/java.net.spi.InetAddressResolverProvider}.
 */
public class PublicOnlyResolverProvider extends InetAddressResolverProvider {

	/** Hosts que se están descargando (los añade y quita {@link FeedFetcher}). */
	static final Set<String> GUARDED = ConcurrentHashMap.newKeySet();

	@Override
	public InetAddressResolver get(Configuration configuration) {
		return guarding(configuration.builtinResolver());
	}

	/** Envuelve un resolvedor: filtra las direcciones privadas de los hosts vigilados. */
	static InetAddressResolver guarding(InetAddressResolver builtin) {
		return new InetAddressResolver() {

			@Override
			public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
				Stream<InetAddress> all = builtin.lookupByName(host, policy);
				if (host == null || !GUARDED.contains(host.toLowerCase(java.util.Locale.ROOT))) {
					return all;
				}
				var allowed = all.filter(a -> !isPrivate(a)).toList();
				if (allowed.isEmpty()) {
					throw new UnknownHostException(host + ": only private addresses");
				}
				return allowed.stream();
			}

			@Override
			public String lookupByAddress(byte[] addr) throws UnknownHostException {
				return builtin.lookupByAddress(addr);
			}

		};
	}

	@Override
	public String name() {
		return "hobbycenter-public-only";
	}

	static boolean isPrivate(InetAddress a) {
		byte[] b = a.getAddress();
		boolean uniqueLocal = b.length == 16 && (b[0] & 0xfe) == 0xfc;
		return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
				|| a.isMulticastAddress() || uniqueLocal;
	}

}
