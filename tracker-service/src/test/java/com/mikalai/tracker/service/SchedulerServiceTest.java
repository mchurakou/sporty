package com.mikalai.tracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for schedule/cancel mechanics and the "no silent cancel" guard. */
class SchedulerServiceTest {

  private ScheduledExecutorService scheduler;
  private ExecutorService worker;
  private ScorePollService pollService;
  private SchedulerService service;

  @BeforeEach
  void setUp() {
    scheduler = Executors.newScheduledThreadPool(1);
    worker = Executors.newVirtualThreadPerTaskExecutor();
    pollService = mock(ScorePollService.class);
    service = new SchedulerServiceImpl(scheduler, worker, pollService, Duration.ofMillis(100));
  }

  @AfterEach
  void tearDown() {
    scheduler.shutdownNow();
    worker.shutdownNow();
  }

  @Test
  void schedulesRepeatedlyAtFixedRate() {
    service.schedule("e1");

    await().atMost(3, TimeUnit.SECONDS)
        .untilAsserted(() -> verify(pollService, atLeast(3)).poll("e1"));
  }

  @Test
  void cancelStopsFurtherTicks() throws InterruptedException {
    service.schedule("e1");
    await().atMost(3, TimeUnit.SECONDS).until(() -> pollCount() >= 2);

    service.cancel("e1");

    int afterCancel = pollCount();
    Thread.sleep(400);
    // Allow at most one in-flight tick already submitted before cancel.
    assertThat(pollCount()).isLessThanOrEqualTo(afterCancel + 1);
  }

  @Test
  void failingPollDoesNotKillSchedule() {
    doThrow(new RuntimeException("boom")).when(pollService).poll("e1");

    service.schedule("e1");

    await().atMost(3, TimeUnit.SECONDS)
        .untilAsserted(() -> verify(pollService, atLeast(3)).poll("e1"));
  }

  private int pollCount() {
    return mockingDetails(pollService).getInvocations().size();
  }
}
