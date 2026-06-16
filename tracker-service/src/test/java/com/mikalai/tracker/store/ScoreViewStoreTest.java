package com.mikalai.tracker.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikalai.tracker.dto.EventScoreView;
import com.mikalai.tracker.dto.Score;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Unit tests for the in-memory read-model: latest score wins, update count, isolation. */
class ScoreViewStoreTest {

  private final ScoreViewStore store = new ScoreViewStore();

  @Test
  void keepsLatestScoreAndCountsUpdates() {
    store.apply(new Score("1234", "0:0"));
    store.apply(new Score("1234", "1:0"));
    store.apply(new Score("1234", "1:1"));

    EventScoreView view = byId().get("1234");
    assertThat(view.currentScore()).isEqualTo("1:1");
    assertThat(view.updateCount()).isEqualTo(3L);
    assertThat(view.lastUpdated()).isNotNull();
  }

  @Test
  void tracksEventsIndependently() {
    store.apply(new Score("a", "1:0"));
    store.apply(new Score("a", "2:0"));
    store.apply(new Score("b", "0:1"));

    Map<String, EventScoreView> views = byId();
    assertThat(views).hasSize(2);
    assertThat(views.get("a").updateCount()).isEqualTo(2L);
    assertThat(views.get("b").updateCount()).isEqualTo(1L);
  }

  private Map<String, EventScoreView> byId() {
    return store.snapshot().stream()
        .collect(Collectors.toMap(EventScoreView::eventId, Function.identity()));
  }
}
