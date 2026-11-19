package com.hobbycenter.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.config.SecurityConfig;
import com.hobbycenter.identity.domain.User;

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

	public AccessToken issue(User user) {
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
			.build();
		String token = encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new AccessToken(token, props.accessTokenTtl().toSeconds());
	}

}
