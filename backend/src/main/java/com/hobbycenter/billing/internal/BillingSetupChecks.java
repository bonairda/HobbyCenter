package com.hobbycenter.billing.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SetupChecks;

/** Puesta en marcha (ADR-110): pagos de Premium con Stripe (opcional: sin ellos todo es gratis). */
@Component
class BillingSetupChecks implements SetupChecks {

	private final BillingProperties props;

	BillingSetupChecks(BillingProperties props) {
		this.props = props;
	}

	@Override
	public List<SetupCheck> setupChecks() {
		return List.of(new SetupCheck("payments", Level.OPTIONAL, props.enabled(), "/admin/billing",
				"admin.billing.read", 62));
	}

}
