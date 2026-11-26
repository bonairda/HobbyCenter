package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Buscar personas y sugerencias por amigos en común (ADR-073). */
@IntegrationTest
class PeopleTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void searchRespectsPrivacyAndBlocks() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn me = auth.registerVerifyAndLogin();
		LoggedIn open = auth.registerVerifyAndLogin();
		LoggedIn hidden = auth.registerVerifyAndLogin();
		LoggedIn blocker = auth.registerVerifyAndLogin();
		jdbc.sql("UPDATE profiles SET visibility = 'PRIVATE' WHERE user_id = (SELECT id FROM users WHERE username = :u)")
			.param("u", hidden.username())
			.update();
		send(blocker, "PUT", "/api/v1/me/blocks/" + me.username());

		assertThat(send(me, "GET", "/api/v1/people?q=@" + open.username())).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].user.username").isEqualTo(open.username());
			assertThat(json).extractingPath("$[0].following").isEqualTo(false);
		});
		assertThat(send(me, "GET", "/api/v1/people?q=" + hidden.username())).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		assertThat(send(me, "GET", "/api/v1/people?q=" + blocker.username())).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		assertThat(send(me, "GET", "/api/v1/people?q=" + me.username())).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		// Comodines de LIKE escapados
		assertThat(send(me, "GET", "/api/v1/people?q=%25%25")).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(mvc.get().uri("/api/v1/people?q=ab").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void suggestsFriendsOfFriendsFirst() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn me = auth.registerVerifyAndLogin();
		LoggedIn friend = auth.registerVerifyAndLogin();
		LoggedIn friendOfFriend = auth.registerVerifyAndLogin();
		befriend(me, friend);
		befriend(friend, friendOfFriend);

		assertThat(send(me, "GET", "/api/v1/me/people/suggestions")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].user.username").isEqualTo(friendOfFriend.username());
			assertThat(json).extractingPath("$[0].mutualFriends").isEqualTo(1);
			assertThat(json).extractingPath("$[*].user.username").asArray().doesNotContain(friend.username(),
					me.username());
		});
		// Tras seguirle, deja de sugerirse
		send(me, "PUT", "/api/v1/me/following/" + friendOfFriend.username());
		assertThat(send(me, "GET", "/api/v1/me/people/suggestions")).bodyJson()
			.extractingPath("$[*].user.username")
			.asArray()
			.doesNotContain(friendOfFriend.username());
	}

	private void befriend(LoggedIn a, LoggedIn b) {
		MvcTestResult sent = mvc.post()
			.uri("/api/v1/me/friends/requests")
			.header(HttpHeaders.AUTHORIZATION, a.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"" + b.username() + "\"}")
			.exchange();
		String id = JsonPath.read(AuthTestSupport.contentOf(sent.getResponse()), "$.id");
		assertThat(send(b, "POST", "/api/v1/me/friends/requests/" + id + "/accept")).hasStatus(HttpStatus.NO_CONTENT);
	}

	private MvcTestResult send(LoggedIn who, String method, String uri) {
		return mvc.method(org.springframework.http.HttpMethod.valueOf(method))
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.exchange();
	}

}
