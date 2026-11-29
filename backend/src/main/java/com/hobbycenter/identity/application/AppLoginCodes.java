package com.hobbycenter.identity.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/**
 * Códigos de un solo uso para terminar en la app móvil un inicio de sesión hecho en el
 * navegador del sistema (Google, ADR-058). Se guarda el hash; caducan a los 2 minutos.
 */
@Service
@Transactional
public class AppLoginCodes {

	static final Duration TTL = Duration.ofMinutes(2);

	private static final SecureRandom RANDOM = new SecureRandom();

	/** Sesión creada al canjear: refresh token (va a la cookie) y ruta de vuelta. */
	public record Exchanged(String refreshToken, String returnUrl, UUID userId) {
	}

	private final JdbcClient jdbc;

	private final RefreshTokenService refreshTokens;

	private final Clock clock;

	AppLoginCodes(JdbcClient jdbc, RefreshTokenService refreshTokens, Clock clock) {
		this.jdbc = jdbc;
		this.refreshTokens = refreshTokens;
		this.clock = clock;
	}

	String issue(UUID userId, String returnUrl) {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		jdbc.sql("DELETE FROM app_login_codes WHERE expires_at < :now").param("now", Timestamp.from(clock.instant())).update();
		jdbc.sql("""
				INSERT INTO app_login_codes (code_hash, user_id, return_url, expires_at) VALUES (:h, :u, :r, :exp)
				""")
			.param("h", hash(code))
			.param("u", userId)
			.param("r", returnUrl == null ? "/" : returnUrl)
			.param("exp", Timestamp.from(clock.instant().plus(TTL)))
			.update();
		return code;
	}

	/** Canjea el código (una sola vez y antes de caducar) por una sesión nueva. */
	public Exchanged exchange(String code, ClientInfo client) {
		record Row(UUID userId, String returnUrl) {
		}
		Row row = code == null || code.isBlank() ? null : jdbc.sql("""
				UPDATE app_login_codes SET used_at = :now
				WHERE code_hash = :h AND used_at IS NULL AND expires_at > :now
				RETURNING user_id, return_url
				""")
			.param("h", hash(code.strip()))
			.param("now", Timestamp.from(clock.instant()))
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2)))
			.optional()
			.orElse(null);
		if (row == null) {
			throw ApiException.badRequest("invalid-token", "The code is invalid, used or expired");
		}
		return new Exchanged(refreshTokens.create(row.userId(), client), row.returnUrl(), row.userId());
	}

	private static String hash(String code) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
