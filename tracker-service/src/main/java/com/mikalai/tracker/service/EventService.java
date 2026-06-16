package com.mikalai.tracker.service;

import java.util.Set;

/**
 * Owns the live-set for partitions assigned to this instance and drives the
 * scheduler lifecycle — see {@link EventServiceImpl}.
 */
public interface EventService {

  /**
   * Marks an event live and schedules polling; idempotent for repeated live.
   *
   * @param eventId   the event identifier
   * @param partition the source Kafka partition (used to release on rebalance)
   */
  void onLive(String eventId, int partition);

  /**
   * Marks an event not-live and cancels polling; idempotent when not live.
   *
   * @param eventId the event identifier
   */
  void onNotLive(String eventId);

  /**
   * Releases all owned events on the given (revoked) partitions during a rebalance.
   *
   * @param partitions the revoked partition numbers
   */
  void cancelPartitions(Set<Integer> partitions);
}
