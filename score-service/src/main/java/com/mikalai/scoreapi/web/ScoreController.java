package com.mikalai.scoreapi.web;

import com.mikalai.scoreapi.dto.ScoreDto;
import com.mikalai.scoreapi.service.MatchScoreService;
import io.swagger.v3.oas.annotations.Operation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the mock external score endpoint. The returned score advances on
 * every call (see {@link MatchScoreService}).
 */
@RestController
public class ScoreController {

  private static final Logger log = LoggerFactory.getLogger(ScoreController.class);

  private final MatchScoreService matchScoreService;

  public ScoreController(MatchScoreService matchScoreService) {
    this.matchScoreService = matchScoreService;
  }

  @Operation(summary = "Current score for an event; advances randomly on each call")
  @GetMapping("/score/{eventId}")
  public ScoreDto score(@PathVariable String eventId) {
    String currentScore = matchScoreService.advanceAndGet(eventId);
    log.info("score-service GET /score/{} -> {}", eventId, currentScore);
    return new ScoreDto(eventId, currentScore);
  }
}
