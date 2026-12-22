package com.hobbycenter.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PublicAddressesTests {

	@ParameterizedTest
	@CsvSource({ "127.0.0.1,true", "10.0.0.1,true", "169.254.169.254,true", "100.64.0.1,true", "100.127.9.9,true",
			"100.128.0.1,false", "0.1.2.3,true", "::1,true", "fd00::1,true", "64:ff9b::7f00:1,true", "::ffff:10.0.0.1,true",
			"1.1.1.1,false", "2606:4700::1111,false" })
	void knowsWhatIsPrivate(String address, boolean expected) throws Exception {
		assertThat(PublicAddresses.isPrivate(InetAddress.getByName(address))).isEqualTo(expected);
	}

}
