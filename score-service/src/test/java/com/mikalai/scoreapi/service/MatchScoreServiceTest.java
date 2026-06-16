package com.mikalai.scoreapi.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Unit test: score strictly increases by one per call and keeps {@code h:a} format. */
class MatchScoreServiceTest {

  private final MatchScoreService service = new MatchScoreService();

  @Test
  void scoreStrictlyIncreasesByOneAndStaysFormatted() {
    String first = service.advanceAndGet("e1");
    assertThat(first).matches("\\d+:\\d+");
    assertThat(total(first)).isEqualTo(1);

    int previousTotal = total(first);
    for (int i = 0; i < 25; i++) {
      String next = service.advanceAndGet("e1");
      assertThat(next).matches("\\d+:\\d+");
      assertThat(total(next)).isEqualTo(previousTotal + 1);
      previousTotal = total(next);
    }
  }

  @Test
  void eventsAreTrackedIndependently() {
    service.advanceAndGet("a");
    service.advanceAndGet("a");
    String b = service.advanceAndGet("b");
    assertThat(total(b)).isEqualTo(1);
  }

  private static int total(String score) {
    String[] parts = score.split(":");
    return Integer.parseInt(parts[0]) + Integer.parseInt(parts[1]);
  }
}
