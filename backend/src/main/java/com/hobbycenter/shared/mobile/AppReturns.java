package com.hobbycenter.shared.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.web.ApiException;

/**
 * Cómo acabó algo que la app empezó en el navegador del sistema: entrar con Google o vincular Steam
 * (ADR-229). La vuelta es una dirección de nuestro dominio, y Android abre la app con ella antes de
 * que el navegador siga hasta la página final. La app pregunta entonces aquí con el {@code state} de
 * esa dirección, que es aleatorio y solo conoce quien hizo el intento. Se entrega una sola vez.
 */
@Service
public class AppReturns {

	private static final Logger log = LoggerFactory.getLogger(AppReturns.class);

	/** Lo que dura el código de un solo uso que puede llevar dentro. */
	private static final Duration TTL = Duration.ofMinutes(2);

	private final JdbcClient jdbc;

	private final SecretCipher cipher;

	private final Clock clock;

	AppReturns(JdbcClient jdbc, SecretCipher cipher, Clock clock) {
		this.jdbc = jdbc;
		this.cipher = cipher;
		this.clock = clock;
	}

	/** @param path página de la web, con sus parámetros ({@code /auth/app-callback?code=…}) */
	public void remember(String state, String path) {
		if (state == null || state.isBlank()) {
			return;
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("DELETE FROM app_returns WHERE expires_at < :now").param("now", now).update();
		byte[] encrypted;
		try {
			encrypted = cipher.encrypt(path);
		}
		catch (ApiException ex) {
			// Sin clave de cifrado no se guarda: queda la vuelta por el navegador
			log.warn("App return not stored: {}", ex.type());
			return;
		}
		jdbc.sql("""
				INSERT INTO app_returns (state_hash, path, expires_at) VALUES (:h, :p, :exp)
				ON CONFLICT (state_hash) DO NOTHING
				""")
			.param("h", hash(state))
			.param("p", encrypted)
			.param("exp", Timestamp.from(clock.instant().plus(TTL)))
			.update();
	}

	/** La página a la que ir; vacío si el servidor aún no ha terminado o ya se entregó. */
	public Optional<String> take(String state) {
		if (state == null || state.isBlank()) {
			return Optional.empty();
		}
		return jdbc.sql("DELETE FROM app_returns WHERE state_hash = :h RETURNING path, expires_at > :now AS alive")
			.param("h", hash(state))
			.param("now", Timestamp.from(clock.instant()))
			.query((rs, n) -> rs.getBoolean("alive") ? rs.getBytes("path") : null)
			.list()
			.stream()
			.filter(java.util.Objects::nonNull)
			.findFirst()
			.map(cipher::decrypt);
	}

	private static String hash(String state) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(state.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
