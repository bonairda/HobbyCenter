package com.hobbycenter.engagement.internal;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.engagement.internal.EngagementDtos.Metric;

import jakarta.annotation.PreDestroy;

/**
 * Agrupa los recálculos de logros y retos por persona (ADR-109). Una importación de 2.000 filas
 * lanzaba 2.000 eventos y cada uno recalculaba sobre toda la colección; ahora los eventos solo
 * apuntan qué falta por recalcular y, cada segundo, se hace una vez por persona. Al apagar la
 * instancia se vacía la cola para no perder nada.
 */
@Component
class EvaluationQueue {

	private static final Logger log = LoggerFactory.getLogger(EvaluationQueue.class);

	/** Lo pendiente de cada persona: métricas de logros y si hay que mirar los retos. */
	private record Pending(Set<Metric> metrics, boolean goals) {
	}

	private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

	private final AchievementService achievements;

	private final GoalService goals;

	EvaluationQueue(AchievementService achievements, GoalService goals) {
		this.achievements = achievements;
		this.goals = goals;
	}

	void request(UUID userId, Set<Metric> metrics, boolean goals) {
		Set<Metric> mine = EnumSet.noneOf(Metric.class);
		mine.addAll(metrics);
		pending.merge(userId, new Pending(mine, goals), (a, b) -> {
			Set<Metric> all = EnumSet.noneOf(Metric.class);
			all.addAll(a.metrics());
			all.addAll(b.metrics());
			return new Pending(all, a.goals() || b.goals());
		});
	}

	@Scheduled(fixedDelayString = "${hobbycenter.engagement.evaluation-delay:1000}")
	void drain() {
		for (UUID userId : Set.copyOf(pending.keySet())) {
			Pending p = pending.remove(userId);
			if (p == null) {
				continue;
			}
			try {
				if (!p.metrics().isEmpty()) {
					achievements.evaluate(userId, p.metrics());
				}
				if (p.goals()) {
					goals.evaluate(userId);
				}
			}
			catch (RuntimeException ex) {
				log.warn("Achievement/goal evaluation failed for {}", userId, ex);
			}
		}
	}

	@PreDestroy
	void flush() {
		drain();
	}

}
