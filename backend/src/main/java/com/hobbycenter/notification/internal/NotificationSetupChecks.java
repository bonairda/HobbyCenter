package com.hobbycenter.notification.internal;

import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SetupChecks;

/**
 * Puesta en marcha (ADR-110): un servidor de correo de verdad (sin él no llegan las verificaciones de
 * cuenta) y, opcionalmente, los avisos push del navegador y de la app.
 */
@Component
class NotificationSetupChecks implements SetupChecks {

	/** Servidores de prueba (Mailpit en local): el correo no sale de la máquina. */
	private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "mailpit", "");

	private final NotificationProperties props;

	private final String mailHost;

	private final FcmSender fcm;

	NotificationSetupChecks(NotificationProperties props, @Value("${spring.mail.host:}") String mailHost,
			FcmSender fcm) {
		this.fcm = fcm;
		this.props = props;
		this.mailHost = mailHost == null ? "" : mailHost.strip().toLowerCase(java.util.Locale.ROOT);
	}

	@Override
	public List<SetupCheck> setupChecks() {
		return List.of(new SetupCheck("email", Level.REQUIRED, !LOCAL_HOSTS.contains(mailHost), null, "config.read", 20),
				new SetupCheck("webPush", Level.RECOMMENDED, props.vapid().configured(), null, "config.read", 40),
				// Con una cuenta de servicio que no se puede leer sigue pendiente
				new SetupCheck("mobilePush", Level.OPTIONAL, fcm.enabled(), null, "config.read", 61));
	}

}
