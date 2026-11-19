package com.hobbycenter.entitlements;

import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.hobbycenter.shared.web.ApiException;

/**
 * 403 con {@code type .../problems/entitlement-required} y la feature que falta
 * (contrato de Documentacion/05-api-rest.md).
 */
public class EntitlementRequiredException extends ApiException {

	public EntitlementRequiredException(String featureKey, Long limit) {
		super(HttpStatus.FORBIDDEN, "entitlement-required",
				limit == null ? "Feature '" + featureKey + "' is not available for your account"
						: "Limit of feature '" + featureKey + "' reached (" + limit + ")",
				props(featureKey, limit));
	}

	private static Map<String, Object> props(String featureKey, Long limit) {
		Map<String, Object> props = new HashMap<>();
		props.put("feature", featureKey);
		if (limit != null) {
			props.put("limit", limit);
		}
		return props;
	}

}
