package com.hobbycenter.notification.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Envío Web Push sin dependencias externas (ADR-045): cifrado del mensaje con
 * {@code aes128gcm} (RFC 8291 / RFC 8188) y autenticación VAPID (RFC 8292) con JWT ES256.
 */
@Component
class WebPushSender {

	private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

	private static final Base64.Decoder B64D = Base64.getUrlDecoder();

	private static final int RECORD_SIZE = 4096;

	private final NotificationProperties.Vapid vapid;

	private final Clock clock;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private final SecureRandom random = new SecureRandom();

	WebPushSender(NotificationProperties props, Clock clock) {
		this.vapid = props.vapid();
		this.clock = clock;
	}

	boolean enabled() {
		return vapid.configured();
	}

	String publicKey() {
		return vapid.publicKey();
	}

	/** Resultado de un envío: código HTTP del servicio push (201 = aceptado). */
	record Result(int status, String body) {

		boolean ok() {
			return status >= 200 && status < 300;
		}

		/** La suscripción ya no existe: hay que borrarla. */
		boolean gone() {
			return status == 404 || status == 410;
		}

	}

	Result send(String endpoint, String p256dh, String auth, byte[] payload) {
		try {
			byte[] body = encrypt(B64D.decode(p256dh), B64D.decode(auth), payload);
			HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
				.timeout(Duration.ofSeconds(15))
				.header("Content-Encoding", "aes128gcm")
				.header("Content-Type", "application/octet-stream")
				.header("TTL", "86400")
				.header("Urgency", "normal")
				.header("Authorization", "vapid t=" + jwt(endpoint) + ", k=" + vapid.publicKey())
				.POST(HttpRequest.BodyPublishers.ofByteArray(body))
				.build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			return new Result(response.statusCode(), response.body());
		}
		catch (IOException ex) {
			throw new IllegalStateException("Push service unreachable: " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted", ex);
		}
		catch (GeneralSecurityException | IllegalArgumentException ex) {
			throw new IllegalArgumentException("Invalid subscription keys: " + ex.getMessage(), ex);
		}
	}

	// --- RFC 8291: cifrado del mensaje --------------------------------------------------

	byte[] encrypt(byte[] uaPublic, byte[] authSecret, byte[] payload) throws GeneralSecurityException {
		ECParameterSpec params = p256();
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec("secp256r1"));
		KeyPair ephemeral = generator.generateKeyPair();
		byte[] asPublic = encode((ECPublicKey) ephemeral.getPublic());

		KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
		agreement.init(ephemeral.getPrivate());
		agreement.doPhase(decodePublic(uaPublic, params), true);
		byte[] ecdhSecret = agreement.generateSecret();

		byte[] keyInfo = concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }, uaPublic, asPublic);
		byte[] ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32);
		byte[] salt = new byte[16];
		random.nextBytes(salt);
		byte[] cek = hkdf(salt, ikm, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }), 16);
		byte[] nonce = hkdf(salt, ikm, concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }), 12);

		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
		byte[] ciphertext = cipher.doFinal(concat(payload, new byte[] { 2 }));

		ByteBuffer header = ByteBuffer.allocate(16 + 4 + 1 + asPublic.length);
		header.put(salt).putInt(RECORD_SIZE).put((byte) asPublic.length).put(asPublic);
		return concat(header.array(), ciphertext);
	}

	/** HKDF-SHA256 (extract + expand de un bloque). */
	static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(salt, "HmacSHA256"));
		byte[] prk = mac.doFinal(ikm);
		mac.init(new SecretKeySpec(prk, "HmacSHA256"));
		byte[] okm = mac.doFinal(concat(info, new byte[] { 1 }));
		return Arrays.copyOf(okm, length);
	}

	// --- RFC 8292: VAPID ---------------------------------------------------------------------

	String jwt(String endpoint) throws GeneralSecurityException {
		URI uri = URI.create(endpoint);
		String audience = uri.getScheme() + "://" + uri.getAuthority();
		long exp = clock.instant().plus(Duration.ofHours(12)).getEpochSecond();
		String header = B64.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
		String claims = B64.encodeToString("{\"aud\":\"%s\",\"exp\":%d,\"sub\":\"%s\"}".formatted(audience, exp,
				vapid.subject()).getBytes(StandardCharsets.UTF_8));
		Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
		signature.initSign(privateKey());
		signature.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
		return header + "." + claims + "." + B64.encodeToString(signature.sign());
	}

	private PrivateKey privateKey() throws GeneralSecurityException {
		return KeyFactory.getInstance("EC")
			.generatePrivate(new ECPrivateKeySpec(new BigInteger(1, B64D.decode(vapid.privateKey())), p256()));
	}

	// --- Utilidades EC -------------------------------------------------------------------

	static ECParameterSpec p256() throws GeneralSecurityException {
		AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
		parameters.init(new ECGenParameterSpec("secp256r1"));
		return parameters.getParameterSpec(ECParameterSpec.class);
	}

	static PublicKey decodePublic(byte[] uncompressed, ECParameterSpec params) throws GeneralSecurityException {
		if (uncompressed.length != 65 || uncompressed[0] != 4) {
			throw new GeneralSecurityException("Expected an uncompressed P-256 point");
		}
		BigInteger x = new BigInteger(1, Arrays.copyOfRange(uncompressed, 1, 33));
		BigInteger y = new BigInteger(1, Arrays.copyOfRange(uncompressed, 33, 65));
		return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params));
	}

	static byte[] encode(ECPublicKey key) {
		byte[] out = new byte[65];
		out[0] = 4;
		System.arraycopy(fixed(key.getW().getAffineX()), 0, out, 1, 32);
		System.arraycopy(fixed(key.getW().getAffineY()), 0, out, 33, 32);
		return out;
	}

	private static byte[] fixed(BigInteger value) {
		byte[] raw = value.toByteArray();
		byte[] out = new byte[32];
		int len = Math.min(raw.length, 32);
		System.arraycopy(raw, raw.length - len, out, 32 - len, len);
		return out;
	}

	static byte[] concat(byte[]... parts) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (byte[] p : parts) {
			out.writeBytes(p);
		}
		return out.toByteArray();
	}

}
