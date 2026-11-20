package com.hobbycenter.notification.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Tokens de baja de emails en un clic (RFC 8058): {@code base64url(userId:scope)} firmado
 * con HMAC-SHA256. {@code scope} es un tipo de notificación o {@code DIGEST}. No caducan
 * (un enlace de baja debe seguir sirviendo en emails antiguos) y solo permiten
 * desactivar ese email concreto.
 */
@Component
class UnsubscribeTokens {

	private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

	private final byte[] secret;

	UnsubscribeTokens(@Value("${hobbycenter.identity.jwt-secret}") String jwtSecret) {
		this.secret = ("unsubscribe:" + jwtSecret).getBytes(StandardCharsets.UTF_8);
	}

	record Scope(UUID userId, String scope) {
	}

	String create(UUID userId, String scope) {
		String body = B64.encodeToString((userId + ":" + scope).getBytes(StandardCharsets.UTF_8));
		return body + "." + B64.encodeToString(hmac(body));
	}

	Optional<Scope> verify(String token) {
		if (token == null) {
			return Optional.empty();
		}
		int dot = token.indexOf('.');
		if (dot <= 0) {
			return Optional.empty();
		}
		String body = token.substring(0, dot);
		try {
			byte[] given = Base64.getUrlDecoder().decode(token.substring(dot + 1));
			if (!MessageDigest.isEqual(hmac(body), given)) {
				return Optional.empty();
			}
			String[] parts = new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8).split(":", 2);
			return Optional.of(new Scope(UUID.fromString(parts[0]), parts[1]));
		}
		catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ex) {
			return Optional.empty();
		}
	}

	private byte[] hmac(String value) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
