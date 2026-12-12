package com.hobbycenter.ai.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.hobbycenter.shared.web.PublicAddresses;

import tools.jackson.databind.json.JsonMapper;

/** El proveedor compatible con OpenAI no llega a la red interna salvo que se permita (ADR-112). */
class OpenAiCompatibleProviderTests {

	@Test
	void refusesPrivateAddressesUnlessAllowed() {
		var provider = new OpenAiCompatibleProvider(JsonMapper.builder().build(), false);
		for (String url : new String[] { "http://127.0.0.1:11434/v1", "https://localhost/v1", "http://10.0.0.5/v1",
				"http://169.254.169.254/latest", "http://[::1]:8080/v1" }) {
			assertThatThrownBy(() -> provider.complete(new AiProvider.Connection(url, "m", "k"), "s", "p", Map.of(), 10))
				.as(url)
				.isInstanceOf(AiProvider.ProviderException.class)
				.hasMessageContaining("Private addresses are not allowed");
		}
	}

	@Test
	void privateAndPublicAddresses() throws Exception {
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName("192.168.1.10"))).isTrue();
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName("fd12:3456::1"))).isTrue();
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName("fe80::1"))).isTrue();
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName("2606:4700:4700::1111"))).isFalse();
		assertThatThrownBy(() -> PublicAddresses.requirePublicHost("not a url")).isInstanceOf(IllegalArgumentException.class);
	}

}
