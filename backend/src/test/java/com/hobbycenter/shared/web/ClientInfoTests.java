package com.hobbycenter.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** La IP se guarda como {@code inet}: lo que no lo es no puede tirar el registro. */
class ClientInfoTests {

	@Test
	void ipsComeOutReadyForTheDatabase() {
		assertThat(ClientInfo.cleanIp("[2001:db8::1]")).isEqualTo("2001:db8::1");
		assertThat(ClientInfo.cleanIp("[2001:db8::1]:443")).isEqualTo("2001:db8::1");
		assertThat(ClientInfo.cleanIp("2001:db8:0:0:0:0:0:1")).isEqualTo("2001:db8:0:0:0:0:0:1");
		assertThat(ClientInfo.cleanIp("fe80::1%eth0")).isEqualTo("fe80::1");
		assertThat(ClientInfo.cleanIp("192.0.2.7")).isEqualTo("192.0.2.7");
	}

	@Test
	void whatIsNotAnIpIsLeftOut() {
		assertThat(ClientInfo.cleanIp(null)).isNull();
		assertThat(ClientInfo.cleanIp("unknown")).isNull();
		assertThat(ClientInfo.cleanIp("999.1.1.1")).isNull();
		assertThat(ClientInfo.cleanIp("1:2:3")).isNull();
		assertThat(ClientInfo.cleanIp("")).isNull();
	}

}
