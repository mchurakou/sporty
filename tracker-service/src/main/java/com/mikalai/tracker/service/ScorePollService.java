package com.mikalai.tracker.service;

/**
 * The per-tick poll body for a live event — see {@link ScorePollServiceImpl}.
 */
public interface ScorePollService {

  /**
   * Fetches the current score for the event and publishes it. Fully guarded — a
   * failed fetch or publish only logs; it never throws.
   *
   * @param eventId the event identifier
   */
  void poll(String eventId);
}
