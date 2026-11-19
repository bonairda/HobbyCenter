package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Arranca la aplicación completa contra PostgreSQL real (Testcontainers):
 * migraciones Flyway, validación JPA, seguridad base y endpoints públicos.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class HobbycenterApplicationTests {

	@Autowired
	MockMvcTester mvc;

	@Test
	void healthIsUp() {
		assertThat(mvc.get().uri("/actuator/health")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("UP");
	}

	@Test
	void systemInfoIsPublic() {
		assertThat(mvc.get().uri("/api/v1/system/info")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.name")
			.isEqualTo("HobbyCenter");
	}

	@Test
	void otherEndpointsRequireAuthentication() {
		assertThat(mvc.get().uri("/api/v1/me")).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void openApiIsPublished() {
		assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk();
	}

}
