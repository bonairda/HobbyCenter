package com.hobbycenter.identity.application;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.domain.RefreshToken;
import com.hobbycenter.identity.domain.RefreshTokenRepository;
import com.hobbycenter.identity.events.IdentityEvents.RefreshTokenReused;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/** Refresh tokens rotativos con detección de reutilización por familia. */
@Service
public class RefreshTokenService {

	/** @param familyId la sesión; {@code mfa}: se abrió con el segundo paso */
	public record Rotation(UUID userId, String newToken, UUID familyId, boolean mfa) {
	}

	/** Sesión nueva: token en claro y su familia. */
	public record Opened(String token, UUID familyId) {
	}

	private final RefreshTokenRepository repository;

	private final IdentityProperties props;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	private final RefreshTokenRevoker revoker;

	private final TrustedDevices trusted;

	RefreshTokenService(TrustedDevices trusted, RefreshTokenRepository repository, IdentityProperties props, Clock clock,
			ApplicationEventPublisher events, RefreshTokenRevoker revoker) {
		this.trusted = trusted;
		this.repository = repository;
		this.props = props;
		this.clock = clock;
		this.events = events;
		this.revoker = revoker;
	}

	/** Abre una sesión nueva (familia nueva) y devuelve el token en claro. */
	@Transactional
	public String create(UUID userId, ClientInfo client) {
		return open(userId, client, false).token();
	}

	/**
	 * Como {@link #create}, indicando si la sesión pasó el segundo paso. En un dispositivo solo hay una
	 * por persona: volver a entrar cierra la anterior, que ya no la tiene nadie (ADR-321).
	 */
	@Transactional
	public Opened open(UUID userId, ClientInfo client, boolean mfa) {
		UUID device = parseDevice(client.deviceId());
		if (device != null) {
			repository.revokeOfDevice(userId, device, clock.instant());
		}
		UUID family = UUID.randomUUID();
		return new Opened(createInFamily(userId, family, client, mfa).raw(), family);
	}

	/** La sesión pasa a contar como verificada con el segundo paso (al activarlo en ella). */
	@Transactional
	public void markMfa(UUID userId, UUID familyId) {
		repository.markMfa(userId, familyId);
	}

	private record Created(RefreshToken entity, String raw) {
	}

	private Created createInFamily(UUID userId, UUID familyId, ClientInfo client, boolean mfa) {
		Instant now = clock.instant();
		String raw = TokenHasher.newToken();
		RefreshToken token = repository.save(new RefreshToken(userId, TokenHasher.hash(raw), familyId,
				now.plus(props.refreshTokenTtl()), client.userAgent(), parseIp(client.ip()), now)
			.withSession(mfa, parseDevice(client.deviceId())));
		return new Created(token, raw);
	}

	/**
	 * Rota el token: revoca el actual y emite uno nuevo de la misma familia. Si el
	 * token ya estaba revocado (reutilización) se revoca toda la familia.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public Rotation rotate(String raw, ClientInfo client) {
		Instant now = clock.instant();
		RefreshToken current = repository.findByTokenHash(TokenHasher.hash(raw)).orElseThrow(RefreshTokenService::invalid);
		if (current.getRevokedAt() != null) {
			revoker.revokeFamily(current.getFamilyId(), now);
			events.publishEvent(new RefreshTokenReused(current.getUserId(), current.getFamilyId(), client.ip(),
					client.userAgent()));
			throw invalid();
		}
		if (!current.isActive(now)) {
			throw invalid();
		}
		Created next = createInFamily(current.getUserId(), current.getFamilyId(), client, current.isMfa());
		current.revoke(now, next.entity().getId());
		return new Rotation(current.getUserId(), next.raw(), current.getFamilyId(), current.isMfa());
	}

	/** Cierra la sesión del token dado (revoca su familia). Idempotente. */
	@Transactional
	public void revokeSession(String raw) {
		repository.findByTokenHash(TokenHasher.hash(raw))
			.ifPresent(t -> repository.revokeFamily(t.getFamilyId(), clock.instant()));
	}

	/** Cierra todas las sesiones y olvida los dispositivos recordados (cambio de contraseña, suspensión, baja). */
	@Transactional
	public void revokeAll(UUID userId) {
		trusted.forgetAll(userId);
		repository.revokeAllOfUser(userId, clock.instant());
	}

	@Scheduled(cron = "0 15 3 * * *")
	@Transactional
	public void purgeExpired() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("identity.refresh-purge", java.time.Duration.ofMinutes(10), () -> {
			repository.deleteExpired(clock.instant().minus(java.time.Duration.ofDays(7)));
		});
	}

	public static ApiException invalid() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "invalid-refresh-token", "Session expired, please sign in");
	}

	private static UUID parseDevice(String id) {
		try {
			return id == null ? null : UUID.fromString(id);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static InetAddress parseIp(String ip) {
		if (ip == null) {
			return null;
		}
		// Solo literales IP (sin resolución DNS).
		if (!ip.matches("[0-9a-fA-F:.]+")) {
			return null;
		}
		try {
			return InetAddress.getByName(ip);
		}
		catch (UnknownHostException ex) {
			return null;
		}
	}

	/**
	 * Revoca la familia en una transacción propia, para que la revocación persista
	 * aunque la petición termine en 401.
	 */
	@Service
	static class RefreshTokenRevoker {

		private final RefreshTokenRepository repository;

		RefreshTokenRevoker(RefreshTokenRepository repository) {
			this.repository = repository;
		}

		@Transactional(propagation = Propagation.REQUIRES_NEW)
		public void revokeFamily(UUID familyId, Instant now) {
			repository.revokeFamily(familyId, now);
		}

	}

}
