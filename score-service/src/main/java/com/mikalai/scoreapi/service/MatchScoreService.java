package com.mikalai.scoreapi.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * In-memory mock of an external "live results" source. State is a map of
 * {@code eventId -> [home, away]}, lazily initialised to {@code 0:0}. Each call
 * to {@link #advanceAndGet(String)} increments one randomly chosen side by one,
 * so the score strictly advances over time, simulating a match in progress.
 */
@Service
public class MatchScoreService {

  private static final Logger log = LoggerFactory.getLogger(MatchScoreService.class);

  private final ConcurrentHashMap<String, int[]> scores = new ConcurrentHashMap<>();

  /**
   * Advances the event's score by one goal on a randomly chosen side and
   * returns the new value.
   *
   * @param eventId the event identifier
   * @return the new score formatted as {@code home:away}
   */
  public String advanceAndGet(String eventId) {
    int[] score = scores.compute(eventId, (id, current) -> {
      int[] next = (current == null) ? new int[] {0, 0} : new int[] {current[0], current[1]};
      int side = ThreadLocalRandom.current().nextBoolean() ? 0 : 1;
      next[side]++;
      return next;
    });
    String formatted = score[0] + ":" + score[1];
    log.debug("score-service advanced event {} -> {}", eventId, formatted);
    return formatted;
  }
}
