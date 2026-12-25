package com.hobbycenter.integration.internal;

import com.hobbycenter.shared.crypto.SecretCipher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalHit;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Casos de uso de integraciones: configuración y credenciales (admin), jobs de
 * importación, búsqueda en el catálogo externo e importación de un item a petición de
 * un usuario (ADR-043).
 */
@Service
class IntegrationService {

	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(IntegrationService.class);

	static final String MANAGE = "integration.manage";

	static final String PROPOSE = "content.propose";

	static final String PROPOSALS_PER_DAY = "content.max_proposals_per_day";

	private static final int MAX_FULL_LIMIT = 50_000;

	/** Tope de «todo lo que tenga la fuente»: Scryfall, la mayor, ronda las 100 000 cartas. */
	private static final int ALL_LIMIT = 200_000;

	/** Puestos de popularidad que se ponen al día al sincronizar. */
	private static final int RANKED_ON_SYNC = 2000;

	/** Lotes seguidos que pueden fallar antes de dar la importación por fallida. */
	private static final int MAX_FAILED_BATCHES = 5;

	/** Veces seguidas que se reanuda sola una importación cortada que no avanza (ADR-136). */
	private static final int MAX_RESUMES = 5;

	/** En los parámetros del job: cuántas veces se ha reanudado. */
	private static final String RESUMES = "resumes";

	/** En las cifras del job: el proveedor rechazó las credenciales. */
	private static final String REJECTED = "credentialsRejected";

	/** En los parámetros del job: se vuelve a traer todo lo importado (ADR-279). */
	private static final String AGAIN = "again";

	/** Y la última sincronización que había antes, para devolverla si se detiene. */
	private static final String SYNCED_BEFORE = "syncedBefore";

	private static final int IMPORT_BATCH = 50;

	private final IntegrationRepository integrations;

	private final IntegrationJobRepository jobs;

	private final ExternalReferenceRepository refs;

	private final Map<String, CatalogConnector> connectors;

	private final SecretCipher cipher;

	private final ImportEngine engine;

	private final JobRunner runner;

	private final HobbyCatalog catalog;

	private final EntitlementService entitlements;

	private final IntegrationProperties props;

	private final JsonMapper json;

	private final Clock clock;

	private final RateLimiter limiter;

	private final org.springframework.jdbc.core.simple.JdbcClient jdbc;

	private final com.hobbycenter.content.ItemCatalog items;

	IntegrationService(IntegrationRepository integrations, IntegrationJobRepository jobs,
			ExternalReferenceRepository refs, List<CatalogConnector> connectors, SecretCipher cipher,
			ImportEngine engine, JobRunner runner, HobbyCatalog catalog, EntitlementService entitlements,
			IntegrationProperties props, JsonMapper json, Clock clock, RateLimiter limiter,
			org.springframework.jdbc.core.simple.JdbcClient jdbc, com.hobbycenter.content.ItemCatalog items) {
		this.jdbc = jdbc;
		this.items = items;
		this.limiter = limiter;
		this.integrations = integrations;
		this.jobs = jobs;
		this.refs = refs;
		this.connectors = connectors.stream().collect(Collectors.toMap(CatalogConnector::code, Function.identity()));
		this.cipher = cipher;
		this.engine = engine;
		this.runner = runner;
		this.catalog = catalog;
		this.entitlements = entitlements;
		this.props = props;
		this.json = json;
		this.clock = clock;
	}

	// --- Vistas ----------------------------------------------------------------------

	record IntegrationInfo(Integration integration, String hobbySlug, String targetType, List<String> credentialKeys,
			long references) {
	}

	@Transactional(readOnly = true)
	List<IntegrationInfo> list() {
		return integrations.findAllByOrderByName().stream().map(this::info).toList();
	}

	@Transactional(readOnly = true)
	IntegrationInfo get(String code) {
		return info(integration(code));
	}

	private IntegrationInfo info(Integration i) {
		Optional<ContentTypeSummary> type = catalog.contentType(i.getTargetContentTypeId());
		CatalogConnector connector = connectors.get(i.getConnector());
		return new IntegrationInfo(i, type.map(ContentTypeSummary::hobbySlug).orElse(null),
				type.map(ContentTypeSummary::code).orElse(null),
				connector == null ? List.of() : connector.credentialKeys(), refs.countByIntegrationId(i.getId()));
	}

	/** Integraciones utilizables por los usuarios en un hobby (activas y con credenciales). */
	@Transactional(readOnly = true)
	List<Integration> providers(String hobbySlug) {
		UUID hobbyId = catalog.activeHobby(hobbySlug).map(HobbyCatalog.HobbySummary::id).orElse(null);
		if (hobbyId == null) {
			return List.of();
		}
		return integrations.findAllByOrderByName()
			.stream()
			.filter(i -> i.getHobbyId().equals(hobbyId) && usable(i))
			.toList();
	}

	/** Sección de su hobby (p. ej. el juego de cartas) de lo que trae una integración, o null. */
	String section(Integration i) {
		CatalogConnector connector = connectors.get(i.getConnector());
		if (connector instanceof GenericRestConnector) {
			return catalog.contentType(i.getTargetContentTypeId())
				.map(ContentTypeSummary::setGrouping)
				.map(g -> GenericRestConnector.constant(i.getMapping(), g.group()))
				.orElse(null);
		}
		return connector == null ? null : connector.section();
	}

	// --- Configuración -----------------------------------------------------------------

	/**
	 * @param credentials valores nuevos; los vacíos o ausentes conservan el guardado
	 */
	record ConfigData(boolean active, String scheduleCron, Map<String, Object> mapping,
			Map<String, String> credentials) {
	}

	@Transactional
	IntegrationInfo configure(String code, ConfigData data, Integer expectedVersion) {
		Integration integration = integration(code);
		if (expectedVersion != null && expectedVersion != integration.getVersion()) {
			throw ApiException.conflict("version-conflict", "The resource was modified by someone else");
		}
		String cron = data.scheduleCron() == null || data.scheduleCron().isBlank() ? null : data.scheduleCron().trim();
		if (cron != null && !CronExpression.isValidExpression(cron)) {
			throw ApiException.badRequest("invalid-cron", "scheduleCron: invalid cron expression (6 fields)");
		}
		if (data.credentials() != null && data.credentials().values().stream().anyMatch(v -> v != null && !v.isBlank())) {
			Map<String, String> merged = new LinkedHashMap<>(
					integration.hasCredentials() ? credentials(integration) : Map.of());
			List<String> allowed = connector(integration).credentialKeys();
			data.credentials().forEach((k, v) -> {
				if (allowed.contains(k) && v != null && !v.isBlank()) {
					merged.put(k, v.trim());
				}
			});
			integration.setCredentials(cipher.encrypt(json.writeValueAsString(merged)));
		}
		if (data.active() && !credentialsReady(integration)) {
			throw ApiException.unprocessable("integration-credentials-missing",
					"Save the credentials before activating the integration");
		}
		if (connector(integration) instanceof GenericRestConnector generic) {
			validateRest(generic, data.mapping());
		}
		integration.configure(data.active(), cron, data.mapping());
		integrations.saveAndFlush(integration);
		return info(integration);
	}

	/** Activa una fuente que ya tiene lo que necesita (carga inicial, ADR-110); no cambia lo demás. */
	@Transactional
	void activate(String code) {
		Integration integration = integration(code);
		if (!credentialsReady(integration)) {
			throw ApiException.unprocessable("integration-credentials-missing",
					"Save the credentials before activating the integration");
		}
		integration.configure(true, integration.getScheduleCron(), integration.getMapping());
		integrations.saveAndFlush(integration);
	}

	/**
	 * Fuente nueva configurada desde administración (ADR-065): una API REST con JSON, sin
	 * código. Se crea inactiva; se activa tras probarla.
	 */
	@Transactional
	IntegrationInfo create(String name, String hobbySlug, String typeCode, Map<String, Object> mapping,
			Map<String, String> credentials) {
		if (name == null || name.isBlank() || name.length() > 100) {
			throw ApiException.badRequest("validation", "name: 1-100 characters");
		}
		ContentTypeSummary type = catalog.contentType(hobbySlug, typeCode)
			.orElseThrow(() -> ApiException.notFound("Content type"));
		GenericRestConnector generic = (GenericRestConnector) connectors.get(GenericRestConnector.CODE);
		validateRest(generic, mapping);
		String base = "CUSTOM_" + java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
			.replaceAll("\\p{M}+", "")
			.toUpperCase(java.util.Locale.ROOT)
			.replaceAll("[^A-Z0-9]+", "_")
			.replaceAll("^_+|_+$", "");
		base = base.length() > 26 ? base.substring(0, 26) : base;
		String code = base;
		for (int n = 2; integrations.findByCode(code).isPresent(); n++) {
			code = base + "_" + n;
		}
		Integration integration = new Integration(code, name.strip(), type.hobbyId(), type.id(), GenericRestConnector.CODE,
				mapping);
		if (credentials != null && credentials.get("apiKey") != null && !credentials.get("apiKey").isBlank()) {
			integration.setCredentials(cipher.encrypt(json.writeValueAsString(Map.of("apiKey", credentials.get("apiKey").trim()))));
		}
		integrations.saveAndFlush(integration);
		return info(integration);
	}

	/** Borra una fuente configurada (no las del código); los items importados se quedan en el catálogo. */
	@Transactional
	void delete(String code) {
		Integration integration = integration(code);
		if (!GenericRestConnector.CODE.equals(integration.getConnector())) {
			throw ApiException.unprocessable("integration-builtin", "Built-in integrations cannot be deleted");
		}
		jdbc.sql("DELETE FROM integration_jobs WHERE integration_id = :id").param("id", integration.getId()).update();
		jdbc.sql("DELETE FROM external_references WHERE integration_id = :id").param("id", integration.getId()).update();
		integrations.delete(integration);
	}

	private static void validateRest(GenericRestConnector generic, Map<String, Object> mapping) {
		try {
			generic.validate(mapping);
		}
		catch (ConnectorException ex) {
			throw ApiException.badRequest("invalid-rest-config", ex.getMessage());
		}
	}

	/** Prueba las credenciales guardadas contra el proveedor. */
	@Transactional(readOnly = true)
	void test(String code) {
		Integration integration = integration(code);
		if (!credentialsReady(integration)) {
			throw ApiException.unprocessable("integration-credentials-missing", "The integration has no credentials");
		}
		call(() -> {
			if (connector(integration) instanceof GenericRestConnector generic) {
				generic.testWith(credentials(integration), integration.getMapping());
			}
			else {
				connector(integration).test(credentials(integration));
			}
			return null;
		});
	}

	// --- Jobs ------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	List<IntegrationJob> jobs(String code, int limit) {
		return jobs.findByIntegrationIdOrderByCreatedAtDesc(integration(code).getId(),
				PageRequest.of(0, Math.clamp(limit, 1, 100)));
	}

	/**
	 * Encola un job FULL (los {@code limit} más populares o, con {@code all}, todo lo que falte) o
	 * INCREMENTAL (lo que ha cambiado o, con {@code all}, todo lo ya importado otra vez, ADR-279); se
	 * ejecuta en segundo plano.
	 */
	IntegrationJob startJob(String code, IntegrationJob.Type type, Integer limit, boolean all, UUID requestedBy) {
		return startJob(code, type, type != IntegrationJob.Type.FULL ? all ? Map.of(AGAIN, true) : Map.of()
				: all ? Map.of("all", true) : Map.of("limit", Math.clamp(limit == null ? 100 : limit, 1, MAX_FULL_LIMIT)), requestedBy);
	}

	/**
	 * Vuelve a lanzar una importación que se cortó (el proveedor no respondía, un reinicio…): lo ya
	 * importado no se repite. Se deja tras {@link #MAX_RESUMES} intentos seguidos sin traer nada, o si
	 * el proveedor rechazó las credenciales (ADR-136).
	 * @return si la ha lanzado
	 */
	boolean resumeInterrupted(Integration integration) {
		IntegrationJob last = jobs
			.findFirstByIntegrationIdAndTypeOrderByCreatedAtDesc(integration.getId(), IntegrationJob.Type.FULL)
			.orElse(null);
		if (last == null || last.getStatus() != IntegrationJob.Status.FAILED || last.getFinishedAt() == null
				|| Boolean.TRUE.equals(last.getStats().get(REJECTED)) || !usable(integration)) {
			return false;
		}
		// La que un reinicio cortó en la cola, sin llegar a empezar, no ha gastado ningún intento
		boolean advanced = last.getStartedAt() == null
				|| last.getStats().get("created") instanceof Number n && n.intValue() > 0;
		int before = advanced ? 0
				: last.getParams().get(RESUMES) instanceof Number n ? n.intValue() : 0;
		Instant now = clock.instant();
		if (before >= MAX_RESUMES || last.getFinishedAt().isBefore(now.minus(Duration.ofDays(1)))
				|| last.getFinishedAt().isAfter(now.minus(Duration.ofMinutes(5L * (before + 1))))) {
			return false;
		}
		Map<String, Object> params = new LinkedHashMap<>(last.getParams());
		params.put(RESUMES, before + 1);
		startJob(integration.getCode(), IntegrationJob.Type.FULL, params, last.getRequestedBy());
		return true;
	}

	/**
	 * @param started fuentes que se han puesto en marcha
	 * @param running las que ya estaban importando
	 * @param failed las que no se han podido lanzar
	 */
	record QuickRun(int started, int running, int failed) {
	}

	/** «Actualizar fuentes» (ADR-318): lo nuevo de todas las que se usan y ya tienen algo importado. */
	QuickRun syncAll(UUID requestedBy) {
		return quickRun(i -> refs.countByIntegrationId(i.getId()) == 0 ? null
				: () -> startJob(i.getCode(), IntegrationJob.Type.INCREMENTAL, null, false, requestedBy));
	}

	/**
	 * «Reanudar lo atascado» (ADR-318): lo que se quedó a medias vuelve a empezar aunque ya se hubiera
	 * dejado por imposible o llevara más de un día así. Lo ya importado no se repite.
	 */
	QuickRun resumeStuck(UUID requestedBy) {
		return quickRun(i -> {
			IntegrationJob full = jobs
				.findFirstByIntegrationIdAndTypeOrderByCreatedAtDesc(i.getId(), IntegrationJob.Type.FULL)
				.orElse(null);
			if (failed(full)) {
				Map<String, Object> params = new LinkedHashMap<>(full.getParams());
				params.remove(RESUMES);
				return () -> startJob(i.getCode(), IntegrationJob.Type.FULL, params, requestedBy);
			}
			IntegrationJob sync = jobs
				.findFirstByIntegrationIdAndTypeOrderByCreatedAtDesc(i.getId(), IntegrationJob.Type.INCREMENTAL)
				.orElse(null);
			return failed(sync)
					? () -> startJob(i.getCode(), IntegrationJob.Type.INCREMENTAL, null, false, requestedBy) : null;
		});
	}

	private static boolean failed(IntegrationJob job) {
		return job != null && job.getStatus() == IntegrationJob.Status.FAILED;
	}

	/** @param action lo que hay que lanzar en esa fuente; null = nada */
	private QuickRun quickRun(java.util.function.Function<Integration, Runnable> action) {
		int started = 0;
		int running = 0;
		int failed = 0;
		for (Integration i : integrations.findAllByOrderByName()) {
			if (!usable(i)) {
				continue;
			}
			if (importing(i)) {
				running++;
				continue;
			}
			Runnable run = action.apply(i);
			if (run == null) {
				continue;
			}
			try {
				run.run();
				started++;
			}
			catch (ApiException ex) {
				log.info("Import of {} not started: {}", i.getCode(), ex.getMessage());
				failed++;
			}
		}
		return new QuickRun(started, running, failed);
	}

	private IntegrationJob startJob(String code, IntegrationJob.Type type, Map<String, Object> params,
			UUID requestedBy) {
		Integration integration = integration(code);
		requireUsable(integration);
		if (type == IntegrationJob.Type.SINGLE) {
			throw ApiException.badRequest("validation", "type: use the import endpoint for single items");
		}
		if (importing(integration)) {
			throw ApiException.conflict("job-running", "There is already an import running for this integration");
		}
		if (Boolean.TRUE.equals(params.get(AGAIN))) {
			// Sin huellas ni fecha se pide todo, y si un reinicio lo corta sigue solo con lo que falte (ADR-174)
			if (integration.getLastSyncAt() != null) {
				params = Map.of(AGAIN, true, SYNCED_BEFORE, integration.getLastSyncAt().toString());
			}
			refs.forget(integration.getId());
			integrations.markSynced(integration.getId(), null);
		}
		IntegrationJob job = jobs.save(new IntegrationJob(integration.getId(), type, params, requestedBy, clock.instant()));
		runner.submit(() -> run(job.getId()));
		return job;
	}

	void cancelJob(String code, UUID jobId) {
		if (jobs.requestCancel(jobId, integration(code).getId()) == 0) {
			throw ApiException.notFound("Job");
		}
	}

	/** Ejecución de un job FULL o INCREMENTAL (hilo de {@link JobRunner}). */
	void run(UUID jobId) {
		IntegrationJob job = jobs.findById(jobId).orElseThrow();
		Integration integration = integrations.findById(job.getIntegrationId()).orElseThrow();
		Instant started = clock.instant();
		if (jobs.cancelRequested(jobId)) {
			job.cancel(Map.of(), started);
			jobs.save(job);
			stopRefreshing(job);
			return;
		}
		job.start(started);
		jobs.save(job);
		// Si el proveedor pide esperar, se espera y se sigue: mientras, da señales y se puede detener
		ConnectorHttp.patiently(until -> {
			if (jobs.cancelRequested(jobId)) {
				throw new JobCancelled();
			}
			Map<String, Object> waiting = new LinkedHashMap<>(job.getStats());
			waiting.put("waitingUntil", until.toString());
			job.progress(waiting, clock.instant());
			jobs.save(job);
			jobs.keepQueued(clock.instant());
		}, () -> run(job, integration, started));
	}

	private static final class JobCancelled extends RuntimeException {

	}

	private void run(IntegrationJob job, Integration integration, Instant started) {
		UUID jobId = job.getId();
		ImportEngine.Stats stats = new ImportEngine.Stats();
		try {
			CatalogConnector connector = connector(integration);
			Map<String, String> credentials = credentials(integration);
			List<String> ids;
			List<String> ranking = null;
			boolean incremental = job.getType() == IntegrationJob.Type.INCREMENTAL;
			if (incremental) {
				List<String> known = refs.externalIds(integration.getId());
				// Sin fecha, todo; si un corte lo dejó a medias, sigue con lo que falta (ADR-174)
				List<String> pending = integration.getLastSyncAt() == null
						? refs.pendingExternalIds(integration.getId()) : List.of();
				ids = !pending.isEmpty() ? pending : integration.getLastSyncAt() == null ? known
						: connector.changedSince(credentials, known, integration.getLastSyncAt());
			}
			else {
				boolean all = Boolean.TRUE.equals(job.getParams().get("all"));
				int limit = all ? ALL_LIMIT : ((Number) job.getParams().getOrDefault("limit", 100)).intValue();
				ids = popular(connector, credentials, integration, limit);
				ranking = ids;
				if (all) {
					// Solo lo que falta: si se queda a medias, al relanzarla sigue donde estaba
					Set<String> known = new java.util.HashSet<>(refs.completeExternalIds(integration.getId()));
					ids = ids.stream().filter(id -> !known.contains(id)).toList();
				}
			}
			int failedBatches = 0;
			boolean cancelled = false;
			for (int i = 0; i < ids.size() && !cancelled; i += IMPORT_BATCH) {
				List<String> batch = ids.subList(i, Math.min(ids.size(), i + IMPORT_BATCH));
				try {
					List<ExternalRecord> records = connector.fetch(credentials, integration.getMapping(), batch);
					engine.importRecords(integration, connector, records, false, !incremental, job.getRequestedBy(), stats);
					failedBatches = 0;
				}
				catch (ConnectorException ex) {
					// Un corte pasajero del proveedor no tira una importación de horas
					if (ex.isAuthentication() || ids.size() <= IMPORT_BATCH || ++failedBatches == MAX_FAILED_BATCHES) {
						throw ex;
					}
					stats.error(batch.size() + " items: " + ex.getMessage());
				}
				job.progress(result(stats, ids.size(), i + batch.size()), clock.instant());
				jobs.save(job);
				jobs.keepQueued(clock.instant());
				cancelled = jobs.cancelRequested(jobId);
			}
			refreshPopularity(integration, connector, credentials, ranking);
			if (cancelled) {
				job.cancel(job.getStats(), clock.instant());
				jobs.save(job);
				stopRefreshing(job);
				return;
			}
			job.finish(result(stats, ids.size(), ids.size()), clock.instant());
			if (incremental) {
				integrations.markSynced(integration.getId(), started);
			}
		}
		catch (JobCancelled ex) {
			job.cancel(stats.toMap(), clock.instant());
			stopRefreshing(job);
		}
		catch (RuntimeException ex) {
			Map<String, Object> done = stats.toMap();
			if (ex instanceof ConnectorException c && c.isAuthentication()) {
				done.put(REJECTED, true);
			}
			job.fail(ex.getMessage(), done, clock.instant());
		}
		jobs.save(job);
	}

	/** Detenida a mano: con su fecha de antes, el programador no la vuelve a lanzar para acabarla. */
	private void stopRefreshing(IntegrationJob job) {
		if (job.getParams().get(SYNCED_BEFORE) instanceof String before) {
			integrations.markSynced(job.getIntegrationId(), Instant.parse(before));
		}
	}

	/** @param processed cuántos de los {@code requested} se han mirado ya */
	private static Map<String, Object> result(ImportEngine.Stats stats, int requested, int processed) {
		Map<String, Object> result = new LinkedHashMap<>(stats.toMap());
		result.put("requested", requested);
		result.put("processed", processed);
		return result;
	}

	private static List<String> popular(CatalogConnector connector, Map<String, String> credentials,
			Integration integration, int limit) {
		return connector instanceof GenericRestConnector generic
				? generic.popularWith(credentials, integration.getMapping(), limit)
				: connector.popular(credentials, limit);
	}

	/**
	 * Pone al día el puesto de popularidad (ADR-121). Al sincronizar se vuelve a pedir la lista; si el
	 * proveedor falla, la sincronización vale igual y se queda el puesto anterior.
	 * @param ranking lista recién pedida, o null para pedirla
	 */
	private void refreshPopularity(Integration integration, CatalogConnector connector, Map<String, String> credentials,
			List<String> ranking) {
		try {
			List<String> ids = ranking;
			if (ids == null) {
				int known = refs.externalIds(integration.getId()).size();
				ids = known == 0 ? List.of() : popular(connector, credentials, integration, Math.min(known, RANKED_ON_SYNC));
			}
			engine.rankByPopularity(integration, ids);
		}
		catch (RuntimeException ex) {
			log.info("Popularity of {} not refreshed: {}", integration.getCode(), ex.getMessage());
		}
	}

	// --- Búsqueda e importación a petición ---------------------------------------------

	/**
	 * @param itemId item ya importado de este proveedor
	 * @param similar item del catálogo con un título muy parecido (posible duplicado), si no
	 * está ya importado
	 */
	record Hit(ExternalHit hit, UUID itemId, com.hobbycenter.content.ItemCatalog.ItemSummary similar) {
	}

	/** @param print lo leído en el pie de una carta: si el proveedor encuentra esa impresión, solo esa */
	List<Hit> search(String code, String q, CatalogConnector.PrintRef print, int limit) {
		Integration integration = integration(code);
		requireUsable(integration);
		UUID user = CurrentUser.id();
		if (!CurrentUser.hasAuthority(MANAGE)) {
			entitlements.require(user, PROPOSE);
		}
		if (!limiter.tryAcquire("integration-search|" + user, props.searchesPerMinute(), Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many searches, try again later");
		}
		List<ExternalHit> hits = call(() -> {
			Map<String, String> credentials = credentials(integration);
			List<ExternalHit> exact = print.isEmpty() ? List.of()
					: connector(integration).searchPrint(credentials, print, limit);
			return exact.isEmpty() ? connector(integration).search(credentials, integration.getMapping(), q, limit) : exact;
		});
		Map<String, UUID> imported = engine.importedItems(integration,
				hits.stream().map(ExternalHit::externalId).collect(Collectors.toCollection(LinkedHashSet::new)));
		Map<String, String> platformLabels = optionLabels(integration, "platforms");
		// Con el mismo título pero de otro año o edición no es un duplicado (ADR-148)
		Map<ItemCatalog.Wanted, ItemCatalog.SimilarItem> similar = items.similarItems(integration.getTargetContentTypeId(), null,
				hits.stream().filter(h -> !imported.containsKey(h.externalId())).map(IntegrationService::wanted).toList());
		return hits.stream()
			.map(h -> new Hit(new ExternalHit(h.externalId(), h.title(), h.year(), h.coverUrl(),
					h.platforms().stream().map(p -> platformLabels.getOrDefault(p, p)).toList(), h.set(), h.number()),
					imported.get(h.externalId()),
					Optional.ofNullable(similar.get(wanted(h))).filter(s -> !s.conflict()).map(ItemCatalog.SimilarItem::item).orElse(null)))
			.toList();
	}

	private static ItemCatalog.Wanted wanted(ExternalHit h) {
		return new ItemCatalog.Wanted(h.title(), h.year(), h.set(), h.number());
	}

	/** @param created false si ya estaba importado */
	record Imported(UUID itemId, String hobbySlug, boolean created) {
	}

	/** Máximo de items por lote en la importación guiada. */
	static final int MAX_BATCH = 50;

	/** @param status CREATED, EXISTING o FAILED (con {@code error}) */
	record BatchResult(String externalId, UUID itemId, String status, String error) {
	}

	/**
	 * Importación guiada (ADR-082): varios items del proveedor de una vez; cada uno se importa
	 * por separado y un fallo no detiene el resto. Solo para quien gestiona integraciones.
	 */
	List<BatchResult> importBatch(String code, List<String> externalIds) {
		List<String> ids = externalIds.stream().filter(id -> id != null && !id.isBlank()).distinct().toList();
		if (ids.isEmpty() || ids.size() > MAX_BATCH) {
			throw ApiException.badRequest("validation", "Between 1 and " + MAX_BATCH + " items");
		}
		// La integración tiene que existir y estar activa: si no, falla el lote entero
		requireUsable(integration(code));
		List<BatchResult> out = new java.util.ArrayList<>();
		for (String id : ids) {
			try {
				Imported imported = importOne(code, id);
				out.add(new BatchResult(id, imported.itemId(), imported.created() ? "CREATED" : "EXISTING", null));
			}
			catch (RuntimeException ex) {
				out.add(new BatchResult(id, null, "FAILED", ex.getMessage()));
			}
		}
		return out;
	}

	/**
	 * Importa un item del proveedor (y su juego base si es un DLC). Si ya estaba
	 * importado devuelve el existente sin contar para el límite diario.
	 */
	Imported importOne(String code, String externalId) {
		Integration integration = integration(code);
		requireUsable(integration);
		UUID user = CurrentUser.id();
		String hobbySlug = catalog.contentType(integration.getTargetContentTypeId())
			.map(ContentTypeSummary::hobbySlug)
			.orElse(null);
		UUID existing = engine.importedItems(integration, Set.of(externalId)).get(externalId);
		if (existing != null) {
			return new Imported(existing, hobbySlug, false);
		}
		if (!CurrentUser.hasAuthority(MANAGE)) {
			entitlements.require(user, PROPOSE);
			entitlements.requireBelowLimit(user, PROPOSALS_PER_DAY,
					jobs.countSingleSince(user, clock.instant().minus(Duration.ofDays(1))));
		}
		CatalogConnector connector = connector(integration);
		Map<String, String> credentials = credentials(integration);
		IntegrationJob job = new IntegrationJob(integration.getId(), IntegrationJob.Type.SINGLE,
				Map.of("externalId", externalId), user, clock.instant());
		job.start(clock.instant());
		jobs.save(job);
		ImportEngine.Stats stats = new ImportEngine.Stats();
		try {
			List<ExternalRecord> records = call(
					() -> connector.fetch(credentials, integration.getMapping(), List.of(externalId)));
			if (records.isEmpty()) {
				throw ApiException.notFound("External item");
			}
			ExternalRecord record = records.getFirst();
			if (record.parentExternalId() != null
					&& engine.importedItems(integration, Set.of(record.parentExternalId())).isEmpty()) {
				List<ExternalRecord> parents = call(() -> connector.fetch(credentials, integration.getMapping(),
						List.of(record.parentExternalId())));
				engine.importRecords(integration, connector, parents, false, true, user, stats);
			}
			UUID itemId = engine.importRecords(integration, connector, List.of(record), true, true, user, stats)
				.get(externalId);
			if (itemId == null) {
				throw new ApiException(HttpStatus.BAD_GATEWAY, "integration-import-failed",
						stats.errors.isEmpty() ? "The item could not be imported" : stats.errors.getFirst());
			}
			job.finish(stats.toMap(), clock.instant());
			jobs.save(job);
			return new Imported(itemId, hobbySlug, true);
		}
		catch (RuntimeException ex) {
			job.fail(ex.getMessage(), stats.toMap(), clock.instant());
			jobs.save(job);
			throw ex;
		}
	}

	/** Una ficha con precio se vuelve a pedir como mucho cada {@code PRICE_AGE} (ADR-174). */
	private static final Duration PRICE_AGE = Duration.ofHours(24);

	/**
	 * Pone al día una ficha cuyo precio cambia cada día (una carta) si lleva más de un día sin mirarse.
	 * Lo pide quien la abre; si la fuente falla, se queda como estaba.
	 * @return si la ficha ha cambiado
	 */
	boolean refreshPrices(UUID itemId) {
		Instant now = clock.instant();
		for (ExternalReference ref : refs.findByItemId(itemId)) {
			Integration integration = integrations.findById(ref.getIntegrationId()).orElse(null);
			if (integration == null || !usable(integration) || !connector(integration).livePrices()) {
				continue;
			}
			boolean fresh = ref.getChecksum() != null && ref.getLastSyncedAt() != null
					&& ref.getLastSyncedAt().isAfter(now.minus(PRICE_AGE));
			// Si varias personas la abren a la vez, se pide una; y nadie puede pedir fichas sin parar
			if (fresh || !limiter.tryAcquire("price-refresh|" + ref.getExternalId() + "|" + integration.getId(), 1,
					Duration.ofMinutes(10))
					|| !limiter.tryAcquire("price-refresh|" + CurrentUser.id(), props.searchesPerMinute(),
							Duration.ofMinutes(1))) {
				return false;
			}
			try {
				CatalogConnector connector = connector(integration);
				List<ExternalRecord> records = connector.fetch(credentials(integration), integration.getMapping(),
						List.of(ref.getExternalId()));
				ImportEngine.Stats stats = new ImportEngine.Stats();
				engine.importRecords(integration, connector, records, false, false, null, stats);
				if (stats.unchanged > 0) {
					refs.findByIntegrationIdAndExternalId(integration.getId(), ref.getExternalId()).ifPresent(r -> {
						r.seen(now);
						refs.save(r);
					});
				}
				return stats.updated > 0;
			}
			catch (ConnectorException ex) {
				log.info("Prices of {} {} not refreshed: {}", integration.getCode(), ref.getExternalId(), ex.getMessage());
				return false;
			}
		}
		return false;
	}

	/** Cuántos items quedan por volver a pedir tras una migración (ADR-138). */
	long pendingRefresh(Integration i) {
		return refs.countByIntegrationIdAndChecksumIsNull(i.getId());
	}

	/** Tiene una importación en cola o en curso. */
	boolean importing(Integration i) {
		return jobs.existsByIntegrationIdAndTypeInAndStatusIn(i.getId(),
				Set.of(IntegrationJob.Type.FULL, IntegrationJob.Type.INCREMENTAL),
				Set.of(IntegrationJob.Status.QUEUED, IntegrationJob.Status.RUNNING));
	}

	// --- Internos -----------------------------------------------------------------------

	/** Etiquetas (en el idioma de la petición) de las opciones de un atributo del tipo destino. */
	private Map<String, String> optionLabels(Integration integration, String key) {
		return catalog.publishedSchema(integration.getTargetContentTypeId())
			.flatMap(s -> s.attributes().stream().filter(a -> a.key().equals(key)).findFirst())
			.map(a -> a.options()
				.stream()
				.collect(Collectors.toMap(AttributeDef.Option::value, o -> I18n.resolve(o.label()), (x, y) -> x)))
			.orElse(Map.of());
	}

	private Integration integration(String code) {
		return integrations.findByCode(code).orElseThrow(() -> ApiException.notFound("Integration"));
	}

	boolean usable(Integration i) {
		return i.isActive() && credentialsReady(i);
	}

	/** Tiene las credenciales que pide su conector (algunos proveedores no piden ninguna). */
	boolean credentialsReady(Integration i) {
		CatalogConnector connector = connectors.get(i.getConnector());
		// Las APIs configuradas pueden no pedir clave
		return connector != null && (i.hasCredentials() || connector.credentialKeys().isEmpty()
				|| connector instanceof GenericRestConnector);
	}

	private void requireUsable(Integration i) {
		if (!usable(i)) {
			throw ApiException.unprocessable("integration-inactive", "The integration is not active");
		}
	}

	CatalogConnector connector(Integration i) {
		CatalogConnector connector = connectors.get(i.getConnector());
		if (connector == null) {
			throw ApiException.unprocessable("integration-inactive", "No connector for " + i.getCode());
		}
		return connector;
	}

	Map<String, String> credentials(Integration i) {
		if (!i.hasCredentials()) {
			return Map.of();
		}
		return json.readValue(cipher.decrypt(i.getCredentialsEncrypted()), new TypeReference<Map<String, String>>() {
		});
	}

	/** Traduce los fallos del proveedor a errores de la API. */
	private static <T> T call(java.util.function.Supplier<T> action) {
		try {
			return action.get();
		}
		catch (ConnectorException ex) {
			if (ex.isAuthentication()) {
				throw ApiException.unprocessable("integration-auth-failed",
						"The provider rejected the credentials: " + ex.getMessage());
			}
			throw new ApiException(HttpStatus.BAD_GATEWAY, "integration-unavailable", ex.getMessage());
		}
	}

}
