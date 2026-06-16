package com.mikalai.tracker.service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Default {@link SchedulerService}: a per-event {@link ScheduledFuture} that fires
 * every 10s.
 *
 * <p>Two correctness guarantees are baked in:
 * <ul>
 *   <li><b>No silent cancel:</b> the {@code scheduleAtFixedRate} body never lets
 *       an exception escape — it only hands the blocking poll off to a virtual
 *       thread — so a failed tick can't permanently kill the schedule.</li>
 *   <li><b>No double-schedule / leak:</b> {@code computeIfAbsent} / {@code remove}
 *       on the futures map make repeated live/not-live idempotent and race-safe.</li>
 * </ul>
 */
@Service
public class SchedulerServiceImpl implements SchedulerService {

  private static final Logger log = LoggerFactory.getLogger(SchedulerServiceImpl.class);

  private final ScheduledExecutorService scheduler;
  private final ExecutorService worker;
  private final ScorePollService pollService;
  private final Duration interval;
  private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();

  public SchedulerServiceImpl(
      ScheduledExecutorService pollScheduler,
      ExecutorService pollWorkerExecutor,
      ScorePollService pollService,
      @Value("${score.poll.interval:10s}") Duration interval) {
    this.scheduler = pollScheduler;
    this.worker = pollWorkerExecutor;
    this.pollService = pollService;
    this.interval = interval;
  }

  @Override
  public void schedule(String eventId) {
    futures.computeIfAbsent(eventId, id -> {
      long millis = interval.toMillis();
      log.info("Scheduling polling for event {} every {}ms", id, millis);
      return scheduler.scheduleAtFixedRate(() -> submitTick(id), 0L, millis, TimeUnit.MILLISECONDS);
    });
  }

  private void submitTick(String eventId) {
    // Runs on the timing thread: must never throw, or the fixed-rate schedule dies.
    try {
      worker.submit(() -> pollService.poll(eventId));
    } catch (RejectedExecutionException ex) {
      log.warn("Poll tick for event {} rejected (executor shutting down)", eventId);
    } catch (RuntimeException ex) {
      log.error("Unexpected error submitting poll tick for event {}", eventId, ex);
    }
  }

  @Override
  public void cancel(String eventId) {
    ScheduledFuture<?> future = futures.remove(eventId);
    if (future != null) {
      future.cancel(false);
      log.info("Cancelled polling for event {}", eventId);
    }
  }
}
