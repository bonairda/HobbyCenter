package com.hobbycenter.news.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolver.LookupPolicy;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** El resolvedor descarta las direcciones privadas solo de los hosts que se están descargando. */
class PublicOnlyResolverProviderTests {

	@Test
	void filtersPrivateAddressesOfGuardedHosts() throws Exception {
		InetAddress internal = InetAddress.getByAddress("feed.example", new byte[] { 10, 0, 0, 5 });
		InetAddress external = InetAddress.getByAddress("feed.example", new byte[] { 93, (byte) 184, (byte) 216, 34 });
		InetAddressResolver builtin = new InetAddressResolver() {

			@Override
			public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) {
				return host.startsWith("only-private") ? Stream.of(internal) : Stream.of(internal, external);
			}

			@Override
			public String lookupByAddress(byte[] addr) {
				return "x";
			}

		};
		InetAddressResolver resolver = PublicOnlyResolverProvider.guarding(builtin);
		LookupPolicy policy = LookupPolicy.of(LookupPolicy.IPV4);
		assertThat(resolver.lookupByName("feed.example", policy).toList()).containsExactly(internal, external);
		PublicOnlyResolverProvider.GUARDED.add("feed.example");
		PublicOnlyResolverProvider.GUARDED.add("only-private.example");
		try {
			assertThat(resolver.lookupByName("feed.example", policy).toList()).isEqualTo(List.of(external));
			assertThatThrownBy(() -> resolver.lookupByName("only-private.example", policy))
				.isInstanceOf(UnknownHostException.class);
		}
		finally {
			PublicOnlyResolverProvider.GUARDED.clear();
		}
	}

}
