package com.mikalai.tracker.store;

import com.mikalai.tracker.dto.EventScoreView;
import com.mikalai.tracker.dto.Score;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory read-model holding the latest score per event. Rebuilt
 * from {@code score-updates} on startup since the consumer reads from earliest.
 */
@Component
public class ScoreViewStore {

  private final Map<String, EventScoreView> views = new ConcurrentHashMap<>();

  /** Applies a score update, incrementing the per-event update counter. */
  public void apply(Score score) {
    views.compute(score.eventId(), (id, existing) -> {
      long count = (existing == null) ? 1L : existing.updateCount() + 1L;
      return new EventScoreView(score.eventId(), score.currentScore(), Instant.now(), count);
    });
  }

  public Collection<EventScoreView> snapshot() {
    return List.copyOf(views.values());
  }
}
