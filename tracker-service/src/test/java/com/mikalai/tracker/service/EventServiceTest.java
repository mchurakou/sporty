package com.mikalai.tracker.service;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** Unit tests for live/not-live state transitions and partition ownership. */
class EventServiceTest {

  private final SchedulerService scheduler = mock(SchedulerService.class);
  private final EventService service = new EventServiceImpl(scheduler);

  @Test
  void liveSchedulesOnceAndIsIdempotent() {
    service.onLive("e1", 0);
    service.onLive("e1", 0);

    verify(scheduler, times(1)).schedule("e1");
  }

  @Test
  void notLiveCancelsOnceAndIsIdempotent() {
    service.onLive("e1", 0);
    service.onNotLive("e1");
    service.onNotLive("e1");

    verify(scheduler, times(1)).cancel("e1");
  }

  @Test
  void notLiveWithoutLiveIsNoop() {
    service.onNotLive("ghost");

    verify(scheduler, never()).cancel(anyString());
  }

  @Test
  void cancelPartitionsReleasesOnlyOwnedPartitions() {
    service.onLive("e1", 0);
    service.onLive("e2", 1);

    service.cancelPartitions(Set.of(0));

    verify(scheduler).cancel("e1");
    verify(scheduler, never()).cancel("e2");
  }
}
