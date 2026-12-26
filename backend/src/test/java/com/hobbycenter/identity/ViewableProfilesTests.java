package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.identity.UserDirectory.PublicUser;

/** Ver muchos perfiles a la vez deja pasar a los mismos que preguntar uno a uno (ADR-342). */
@IntegrationTest
class ViewableProfilesTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	UserDirectory users;

	@Test
	void manyProfilesFollowTheSameRulesAsOne() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		UUID me = person(auth, "PRIVATE");
		UUID open = person(auth, "PUBLIC");
		UUID hidden = person(auth, "PRIVATE");
		UUID friend = person(auth, "FRIENDS");
		UUID stranger = person(auth, "FRIENDS");
		UUID blockedByMe = person(auth, "PUBLIC");
		UUID blockedMe = person(auth, "PUBLIC");
		jdbc.sql("INSERT INTO friendships (id, requester_id, addressee_id, status) VALUES (:id, :a, :b, 'ACCEPTED')")
			.param("id", UUID.randomUUID())
			.param("a", friend)
			.param("b", me)
			.update();
		block(me, blockedByMe);
		block(blockedMe, me);

		List<PublicUser> all = List
			.copyOf(users.byIds(List.of(me, open, hidden, friend, stranger, blockedByMe, blockedMe)).values());
		assertThat(all).hasSize(7);
		assertThat(users.viewable(all, me)).containsExactlyInAnyOrder(me, open, friend);
		assertThat(users.viewable(all, null)).containsExactlyInAnyOrder(open, blockedByMe, blockedMe);
		assertThat(users.viewable(all, me))
			.containsExactlyInAnyOrderElementsOf(all.stream().filter(u -> users.canViewProfile(u, me)).map(PublicUser::id).toList());
		assertThat(users.viewable(List.of(), me)).isEmpty();
	}

	private UUID person(AuthTestSupport auth, String visibility) {
		UUID id = jdbc.sql("SELECT id FROM users WHERE username = :u")
			.param("u", auth.registerVerifyAndLogin().username())
			.query(UUID.class)
			.single();
		jdbc.sql("UPDATE profiles SET visibility = :v WHERE user_id = :u").param("v", visibility).param("u", id).update();
		return id;
	}

	private void block(UUID who, UUID whom) {
		jdbc.sql("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (:a, :b)").param("a", who).param("b", whom).update();
	}

}
