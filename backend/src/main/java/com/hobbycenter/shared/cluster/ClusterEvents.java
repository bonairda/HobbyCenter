package com.hobbycenter.shared.cluster;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * Avisos entre instancias del backend con {@code LISTEN/NOTIFY} de PostgreSQL: lo que una
 * instancia publica lo reciben todas (también ella misma). Se usa para el contador de
 * notificaciones en tiempo real (SSE) y para vaciar cachés locales. Un hilo por instancia
 * mantiene una conexión escuchando y se reconecta si se cae. Los mensajes se envían al
 * confirmar la transacción en curso (así funciona NOTIFY) y como mucho 8000 bytes.
 */
@Component
public class ClusterEvents {

	private static final Logger log = LoggerFactory.getLogger(ClusterEvents.class);

	private static final Pattern CHANNEL = Pattern.compile("[a-z_]{1,40}");

	private final JdbcClient jdbc;

	private final DataSource dataSource;

	private final Map<String, List<Consumer<String>>> listeners = new ConcurrentHashMap<>();

	private volatile boolean running = true;

	private volatile Thread thread;

	ClusterEvents(JdbcClient jdbc, DataSource dataSource) {
		this.jdbc = jdbc;
		this.dataSource = dataSource;
	}

	/** Publica en un canal ({@code [a-z_]}). */
	public void publish(String channel, String payload) {
		check(channel);
		jdbc.sql("SELECT pg_notify(:c, :p)").param("c", channel).param("p", payload).query().listOfRows();
	}

	/** Registra un receptor (se llama en el hilo de escucha: debe ser rápido). */
	public synchronized void subscribe(String channel, Consumer<String> listener) {
		check(channel);
		listeners.computeIfAbsent(channel, c -> new CopyOnWriteArrayList<>()).add(listener);
		if (thread == null) {
			thread = Thread.ofPlatform().daemon().name("cluster-events").start(this::loop);
		}
	}

	private void loop() {
		while (running) {
			try (Connection connection = dataSource.getConnection()) {
				connection.setAutoCommit(true);
				try (Statement st = connection.createStatement()) {
					for (String channel : listeners.keySet()) {
						st.execute("LISTEN " + channel);
					}
				}
				PGConnection pg = connection.unwrap(PGConnection.class);
				java.util.Set<String> listening = new java.util.HashSet<>(listeners.keySet());
				while (running) {
					// Canales registrados después de conectar
					for (String channel : listeners.keySet()) {
						if (listening.add(channel)) {
							try (Statement st = connection.createStatement()) {
								st.execute("LISTEN " + channel);
							}
						}
					}
					PGNotification[] notifications = pg.getNotifications(5000);
					if (notifications == null) {
						continue;
					}
					for (PGNotification n : notifications) {
						for (Consumer<String> l : listeners.getOrDefault(n.getName(), List.of())) {
							try {
								l.accept(n.getParameter());
							}
							catch (RuntimeException ex) {
								log.warn("Cluster event listener failed on {}", n.getName(), ex);
							}
						}
					}
				}
			}
			catch (Exception ex) {
				if (running) {
					log.warn("Cluster events connection lost, reconnecting: {}", ex.getMessage());
					try {
						Thread.sleep(2000);
					}
					catch (InterruptedException ie) {
						Thread.currentThread().interrupt();
						return;
					}
				}
			}
		}
	}

	private static void check(String channel) {
		if (!CHANNEL.matcher(channel).matches()) {
			throw new IllegalArgumentException("Invalid channel " + channel);
		}
	}

	@PreDestroy
	void stop() {
		running = false;
	}

}
