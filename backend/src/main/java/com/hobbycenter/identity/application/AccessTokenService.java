package com.hobbycenter.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.config.SecurityConfig;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.shared.security.MfaGuard;

/**
 * Emite el JWT de acceso: {@code sub} = id del usuario, {@code authorities} =
 * roles ({@code ROLE_X}) + permisos. Los cambios de rol se reflejan en el
 * siguiente refresh (≤ 15 min).
 */
@Service
public class AccessTokenService {

	public static final String ISSUER = "hobbycenter";

	public record AccessToken(String value, long expiresInSeconds) {
	}

	private final JwtEncoder encoder;

	private final IdentityProperties props;

	private final Clock clock;

	AccessTokenService(JwtEncoder encoder, IdentityProperties props, Clock clock) {
		this.encoder = encoder;
		this.props = props;
		this.clock = clock;
	}

	/** Claim con el id de quien ve la cuenta de otra persona (ADR-089). */
	public static final String IMPERSONATED_BY = "imp_by";

	/** Duración de «ver como esta persona». */
	public static final java.time.Duration IMPERSONATION_TTL = java.time.Duration.ofMinutes(30);

	/**
	 * Token de solo lectura para ver HobbyCenter como {@code user}: sus permisos de usuario, la
	 * marca de quién lo ve y 30 minutos de vida. Sin refresh: al caducar, se acaba.
	 */
	public AccessToken issueImpersonation(User user, UUID actorId) {
		Instant now = clock.instant();
		List<String> authorities = new ArrayList<>();
		user.roleCodes().forEach(r -> authorities.add("ROLE_" + r));
		authorities.addAll(user.permissionCodes());
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject(user.getId().toString())
			.issuedAt(now)
			.expiresAt(now.plus(IMPERSONATION_TTL))
			.claim("username", user.getUsername())
			.claim(IMPERSONATED_BY, actorId.toString())
			.claim(SecurityConfig.AUTHORITIES_CLAIM, authorities)
			.build();
		String token = encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new AccessToken(token, IMPERSONATION_TTL.toSeconds());
	}

	/**
	 * @param sessionId la sesión (familia de refresh tokens) del token, claim {@code sid}
	 * @param mfa la sesión pasó el segundo paso; {@code enrolled}: la persona lo tiene activado
	 */
	public AccessToken issue(User user, UUID sessionId, boolean mfa, boolean enrolled) {
		Instant now = clock.instant();
		List<String> authorities = new ArrayList<>();
		user.roleCodes().forEach(r -> authorities.add("ROLE_" + r));
		authorities.addAll(user.permissionCodes());
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject(user.getId().toString())
			.issuedAt(now)
			.expiresAt(now.plus(props.accessTokenTtl()))
			.claim("username", user.getUsername())
			.claim(SecurityConfig.AUTHORITIES_CLAIM, authorities)
			.claim(MfaGuard.SESSION_CLAIM, String.valueOf(sessionId))
			.claim(MfaGuard.CLAIM, mfa)
			.claim(MfaGuard.ENROLLED_CLAIM, enrolled)
			.build();
		String token = encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new AccessToken(token, props.accessTokenTtl().toSeconds());
	}

}
