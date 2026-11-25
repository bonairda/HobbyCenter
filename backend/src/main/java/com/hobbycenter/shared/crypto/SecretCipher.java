package com.hobbycenter.shared.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.web.ApiException;

/**
 * Cifrado de secretos guardados en base de datos (credenciales de integraciones, clave del
 * proveedor de IA) con AES-256-GCM: {@code iv (12 bytes) || texto cifrado}. La clave viene de
 * {@code INTEGRATION_ENCRYPTION_KEY}; no se puede cambiar sin volver a introducir los secretos.
 */
@Component
public class SecretCipher {

	private static final int IV_BYTES = 12;

	private static final int TAG_BITS = 128;

	private final SecretKeySpec key;

	private final SecureRandom random = new SecureRandom();

	public SecretCipher(@Value("${hobbycenter.integration.encryption-key:}") String base64Key) {
		this.key = parse(base64Key);
	}

	private static SecretKeySpec parse(String base64) {
		if (base64 == null || base64.isBlank()) {
			return null;
		}
		byte[] raw = Base64.getDecoder().decode(base64.trim());
		if (raw.length != 32) {
			throw new IllegalStateException("hobbycenter.integration.encryption-key must be 32 bytes in Base64");
		}
		return new SecretKeySpec(raw, "AES");
	}

	public byte[] encrypt(String plain) {
		requireKey();
		try {
			byte[] iv = new byte[IV_BYTES];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Could not encrypt credentials", ex);
		}
	}

	public String decrypt(byte[] data) {
		requireKey();
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
			return new String(cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException ex) {
			throw ApiException.unprocessable("invalid-credentials-key",
					"The stored credentials cannot be decrypted with the current key");
		}
	}

	private void requireKey() {
		if (key == null) {
			throw ApiException.unprocessable("encryption-key-missing",
					"INTEGRATION_ENCRYPTION_KEY is not configured on the server");
		}
	}

}
