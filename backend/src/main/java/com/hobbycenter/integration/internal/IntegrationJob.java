package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Ejecución de una importación: completa (populares), incremental o de un item. */
@Entity
@Table(name = "integration_jobs")
class IntegrationJob {

	enum Type {

		/** Importa (o refresca) los N items más populares del proveedor. */
		FULL,
		/** Refresca los items ya importados que cambiaron desde la última sincronización. */
		INCREMENTAL,
		/** Importa un item concreto. */
		SINGLE

	}

	enum Status {

		QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED

	}

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	private UUID integrationId;

	@Enumerated(EnumType.STRING)
	private Type type;

	@Enumerated(EnumType.STRING)
	private Status status;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> params = new HashMap<>();

	private UUID requestedBy;

	private Instant createdAt;

	private Instant startedAt;

	private Instant finishedAt;

	/** Última señal de vida: un job que deja de darlas se quedó a medias (ADR-128). */
	private Instant heartbeatAt;

	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, Object> stats = new HashMap<>();

	private String error;

	protected IntegrationJob() {
	}

	IntegrationJob(UUID integrationId, Type type, Map<String, Object> params, UUID requestedBy, Instant now) {
		this.integrationId = integrationId;
		this.type = type;
		this.status = Status.QUEUED;
		this.params = new HashMap<>(params);
		this.requestedBy = requestedBy;
		this.createdAt = now;
		this.heartbeatAt = now;
	}

	void start(Instant now) {
		this.status = Status.RUNNING;
		this.startedAt = now;
		this.heartbeatAt = now;
	}

	/** Cifras de lo que lleva hecho. */
	void progress(Map<String, Object> stats, Instant now) {
		this.stats = new HashMap<>(stats);
		this.heartbeatAt = now;
	}

	void cancel(Map<String, Object> stats, Instant now) {
		this.status = Status.CANCELLED;
		this.stats = new HashMap<>(stats);
		this.finishedAt = now;
	}

	void finish(Map<String, Object> stats, Instant now) {
		this.status = Status.SUCCEEDED;
		this.stats = new HashMap<>(stats);
		this.finishedAt = now;
	}

	void fail(String error, Map<String, Object> stats, Instant now) {
		this.status = Status.FAILED;
		this.error = error == null ? null : error.length() > 2000 ? error.substring(0, 2000) : error;
		this.stats = new HashMap<>(stats);
		this.finishedAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getIntegrationId() {
		return integrationId;
	}

	Type getType() {
		return type;
	}

	Status getStatus() {
		return status;
	}

	Map<String, Object> getParams() {
		return params;
	}

	UUID getRequestedBy() {
		return requestedBy;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getStartedAt() {
		return startedAt;
	}

	Instant getFinishedAt() {
		return finishedAt;
	}

	Map<String, Object> getStats() {
		return stats;
	}

	String getError() {
		return error;
	}

}
