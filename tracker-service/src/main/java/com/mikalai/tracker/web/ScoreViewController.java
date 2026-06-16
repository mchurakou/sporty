package com.mikalai.tracker.web;

import com.mikalai.tracker.dto.EventScoreView;
import com.mikalai.tracker.store.ScoreViewStore;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Collection;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read/verify endpoint. Returns the latest score for every event from this
 * instance's full read-model view. Verification surface for the
 * end-to-end flow.
 */
@RestController
public class ScoreViewController {

  private final ScoreViewStore store;

  public ScoreViewController(ScoreViewStore store) {
    this.store = store;
  }

  @Operation(summary = "Aggregated latest score for every event")
  @GetMapping("/scores")
  public Collection<EventScoreView> scores() {
    return store.snapshot();
  }
}
