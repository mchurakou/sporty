package com.mikalai.tracker.service;

/**
 * Manages per-event polling schedules that fire every 10s — see
 * {@link SchedulerServiceImpl}.
 */
public interface SchedulerService {

  /**
   * Schedules 10s polling for the event; a no-op if it is already scheduled.
   *
   * @param eventId the event identifier
   */
  void schedule(String eventId);

  /**
   * Cancels polling for the event; a no-op if it is not scheduled.
   *
   * @param eventId the event identifier
   */
  void cancel(String eventId);
}
