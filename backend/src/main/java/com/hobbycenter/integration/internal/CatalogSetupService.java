package com.hobbycenter.integration.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.shared.admin.SetupChecks;
import com.hobbycenter.shared.web.ApiException;

/**
 * Carga inicial del catálogo (ADR-110): con un solo botón, la administración activa las fuentes que
 * no piden clave y lanza en todas las que se pueden usar la importación de lo más popular. Las que
 * piden clave (IGDB, TMDB, Rebrickable) se quedan para cuando se introduzca.
 */
@Service
class CatalogSetupService implements SetupChecks {

	static final int DEFAULT_PER_SOURCE = 200;

	static final int MAX_PER_SOURCE = 5000;

	/**
	 * @param state READY (se puede importar), NEEDS_CREDENTIALS, IMPORTING o UNAVAILABLE (sin conector)
	 * @param imported items importados de esta fuente
	 */
	record Source(String code, String name, String hobby, String hobbyName, boolean active, boolean needsCredentials,
			String state, long imported, IntegrationJob lastJob) {
	}

	/** @param outcome STARTED, ALREADY_RUNNING, NEEDS_CREDENTIALS o FAILED */
	record LoadResult(String code, String outcome, String error) {
	}

	private final IntegrationRepository integrations;

	private final IntegrationJobRepository jobs;

	private final ExternalReferenceRepository refs;

	private final Map<String, CatalogConnector> connectors;

	private final IntegrationService service;

	private final HobbyCatalog hobbies;

	private final com.hobbycenter.configuration.SystemSettings settings;

	CatalogSetupService(IntegrationRepository integrations, IntegrationJobRepository jobs, ExternalReferenceRepository refs,
			List<CatalogConnector> connectors, IntegrationService service, HobbyCatalog hobbies,
			com.hobbycenter.configuration.SystemSettings settings) {
		this.settings = settings;
		this.integrations = integrations;
		this.jobs = jobs;
		this.refs = refs;
		// Por su código, como IntegrationService (no por el nombre del bean)
		this.connectors = connectors.stream()
			.collect(java.util.stream.Collectors.toMap(CatalogConnector::code, java.util.function.Function.identity()));
		this.service = service;
		this.hobbies = hobbies;
	}

	/** Las fuentes de catálogo de los hobbies activos, con lo importado y su última importación. */
	@Transactional(readOnly = true)
	List<Source> sources() {
		List<Source> out = new ArrayList<>();
		Map<UUID, HobbySummary> active = new java.util.HashMap<>();
		hobbies.activeHobbies().forEach(h -> active.put(h.id(), h));
		for (Integration i : integrations.findAllByOrderByName()) {
			Optional<HobbySummary> hobby = Optional.ofNullable(active.get(i.getHobbyId()));
			if (hobby.isEmpty()) {
				continue;
			}
			CatalogConnector connector = connectors.get(i.getConnector());
			IntegrationJob last = jobs.findByIntegrationIdOrderByCreatedAtDesc(i.getId(), PageRequest.of(0, 1))
				.stream()
				.findFirst()
				.orElse(null);
			boolean needs = connector != null && !connector.credentialKeys().isEmpty()
					&& !(connector instanceof GenericRestConnector);
			String state = connector == null ? "UNAVAILABLE"
					: last != null && (last.getStatus() == IntegrationJob.Status.QUEUED
							|| last.getStatus() == IntegrationJob.Status.RUNNING) ? "IMPORTING"
							: service.credentialsReady(i) ? "READY" : "NEEDS_CREDENTIALS";
			out.add(new Source(i.getCode(), i.getName(), hobby.get().slug(),
					com.hobbycenter.shared.i18n.I18n.resolve(hobby.get().name()), i.isActive(), needs, state,
					refs.countByIntegrationId(i.getId()), last));
		}
		return out;
	}

	/**
	 * La carga inicial: activa las fuentes listas que estaban apagadas y lanza en cada una la
	 * importación de los {@code perSource} items más populares. Lo que ya se está importando o pide
	 * clave se salta (y se dice).
	 */
	List<LoadResult> load(int perSource, boolean onlyActive, UUID requestedBy) {
		if (perSource < 1 || perSource > MAX_PER_SOURCE) {
			throw ApiException.badRequest("validation", "perSource: 1-" + MAX_PER_SOURCE);
		}
		List<LoadResult> out = new ArrayList<>();
		for (Source s : sources()) {
			if (onlyActive && !s.active()) {
				continue;
			}
			switch (s.state()) {
				case "IMPORTING" -> out.add(new LoadResult(s.code(), "ALREADY_RUNNING", null));
				case "NEEDS_CREDENTIALS", "UNAVAILABLE" -> out.add(new LoadResult(s.code(), "NEEDS_CREDENTIALS", null));
				default -> {
					try {
						if (!s.active()) {
							service.activate(s.code());
						}
						service.startJob(s.code(), IntegrationJob.Type.FULL, perSource, false, requestedBy);
						out.add(new LoadResult(s.code(), "STARTED", null));
					}
					catch (ApiException ex) {
						out.add(new LoadResult(s.code(), "FAILED", ex.type()));
					}
				}
			}
		}
		return out;
	}

	/** Comprobaciones de la puesta en marcha: catálogo sembrado y claves de las fuentes que las piden. */
	@Override
	public List<SetupCheck> setupChecks() {
		List<Source> sources = sources();
		boolean seeded = sources.stream().anyMatch(s -> s.imported() > 0)
				&& sources.stream().filter(s -> !"NEEDS_CREDENTIALS".equals(s.state()) && !"UNAVAILABLE".equals(s.state()))
					.allMatch(s -> s.imported() > 0);
		boolean keys = sources.stream().filter(Source::needsCredentials).noneMatch(s -> "NEEDS_CREDENTIALS".equals(s.state()));
		return List.of(new SetupCheck("catalog", Level.REQUIRED, seeded, "/admin/setup", "integration.manage", 30),
				new SetupCheck("catalogKeys", Level.RECOMMENDED, keys, "/admin/integrations", "integration.manage", 31),
				new SetupCheck("dataSources", Level.REQUIRED,
						settings.getBoolean(IntegrationSettingDefinitions.SOURCES_REVIEWED, false), "/admin/settings",
						"config.settings.write", 32));
	}

}
