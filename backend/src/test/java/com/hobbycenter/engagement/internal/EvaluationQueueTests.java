package com.hobbycenter.engagement.internal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.hobbycenter.engagement.internal.EngagementDtos.Metric;

/** Los recálculos de una ráfaga de eventos se hacen una sola vez por persona (ADR-109). */
class EvaluationQueueTests {

	@Test
	void manyEventsOfOnePersonAreEvaluatedOnce() {
		AchievementService achievements = mock(AchievementService.class);
		GoalService goals = mock(GoalService.class);
		EvaluationQueue queue = new EvaluationQueue(achievements, goals);
		UUID ana = UUID.randomUUID();
		UUID bob = UUID.randomUUID();

		for (int i = 0; i < 2000; i++) {
			queue.request(ana, Set.of(Metric.COLLECTION_SIZE), true);
		}
		queue.request(ana, Set.of(Metric.COMPLETED), false);
		queue.request(bob, Set.of(Metric.WISHLIST_SIZE), false);
		queue.drain();

		verify(achievements, times(1)).evaluate(ana, EnumSet.of(Metric.COLLECTION_SIZE, Metric.COMPLETED));
		verify(goals, times(1)).evaluate(ana);
		verify(achievements, times(1)).evaluate(bob, EnumSet.of(Metric.WISHLIST_SIZE));
		verify(goals, never()).evaluate(bob);

		// Nada pendiente: el siguiente vaciado no hace nada
		queue.drain();
		verify(achievements, times(2)).evaluate(any(), any());
	}

}
