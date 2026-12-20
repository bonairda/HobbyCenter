package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Entrar desde una IPv6, que el proxy manda entre corchetes, queda en la auditoría y en la sesión. */
@IntegrationTest
class AuditIpTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void signingInFromIpv6IsAudited() throws InterruptedException {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(mvc.post()
			.uri("/api/v1/auth/login")
			.with(request -> {
				request.setRemoteAddr("[2001:db8::7]");
				return request;
			})
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(ana.email(), AuthTestSupport.PASSWORD))
			.exchange()).hasStatusOk();

		String from = " WHERE host(ip) = '2001:db8::7' AND %s = (SELECT id FROM users WHERE username = :u)";
		assertThat(count("SELECT count(*) FROM refresh_tokens" + from.formatted("user_id"), ana)).isEqualTo(1);
		// Los listeners de la auditoría van tras el commit
		Instant deadline = Instant.now().plusSeconds(10);
		String audited = "SELECT count(*) FROM audit_logs" + from.formatted("actor_id") + " AND action = 'auth.login'";
		while (count(audited, ana) == 0 && Instant.now().isBefore(deadline)) {
			Thread.sleep(100);
		}
		assertThat(List.of(count(audited, ana))).containsExactly(1L);
	}

	private long count(String sql, LoggedIn who) {
		return jdbc.sql(sql).param("u", who.username()).query(Long.class).single();
	}

}
