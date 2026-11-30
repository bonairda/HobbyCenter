package com.hobbycenter.marketplace.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.marketplace.internal.ProtectedPaymentService.Status;

/**
 * Pago protegido (ADR-106): con la configuración por defecto está desactivado (la web no lo ofrece y
 * empezar un pago responde 409); los estados solo avanzan por los caminos previstos.
 */
@IntegrationTest
class ProtectedPaymentsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Test
	void disabledByDefault() {
		assertThat(mvc.get().uri("/api/v1/marketplace/protected-payments").exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.enabled").isEqualTo(false);
			assertThat(json).extractingPath("$.feePercent").isEqualTo(5);
			assertThat(json).extractingPath("$.holdDays").isEqualTo(14);
		});
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(mvc.post()
			.uri("/api/v1/marketplace/transactions/" + UUID.randomUUID() + "/protected-payment")
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange()).hasStatus(409).bodyJson().extractingPath("$.type").asString().endsWith("protected-payments-disabled");
	}

	@Test
	void statesOnlyMoveForward() {
		assertThat(Status.REQUIRES_PAYMENT.canMoveTo(Status.HELD)).isTrue();
		assertThat(Status.HELD.canMoveTo(Status.DISPUTED)).isTrue();
		assertThat(Status.DISPUTED.canMoveTo(Status.REFUNDED)).isTrue();
		assertThat(Status.REQUIRES_PAYMENT.canMoveTo(Status.RELEASED)).isFalse();
		assertThat(Status.RELEASED.canMoveTo(Status.REFUNDED)).isFalse();
		assertThat(Status.REFUNDED.open()).isFalse();
		assertThat(ProtectedPaymentService.fee(2500, 5)).isEqualTo(125);
		assertThat(ProtectedPaymentService.fee(999, 5)).isEqualTo(50);
	}

}
