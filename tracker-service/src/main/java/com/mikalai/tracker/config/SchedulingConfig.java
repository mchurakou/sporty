package com.mikalai.tracker.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Splits scheduling from execution: a small platform-thread
 * {@link ScheduledExecutorService} only handles 10s timing, while each tick's
 * blocking poll body runs on a virtual-thread-per-task executor, so a slow
 * external API can't starve the timer even with thousands of live events.
 */
@Configuration
public class SchedulingConfig {

  @Bean(destroyMethod = "shutdown")
  public ScheduledExecutorService pollScheduler() {
    return Executors.newScheduledThreadPool(2, runnable -> {
      Thread thread = new Thread(runnable, "poll-scheduler");
      thread.setDaemon(true);
      return thread;
    });
  }

  @Bean(destroyMethod = "shutdown")
  public ExecutorService pollWorkerExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
  }
}
