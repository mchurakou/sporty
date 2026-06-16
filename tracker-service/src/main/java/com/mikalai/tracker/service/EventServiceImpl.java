package com.mikalai.tracker.service;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Default {@link EventService}. The map value is the source Kafka partition, so
 * {@link #cancelPartitions(Set)} can release exactly the events lost on a rebalance.
 */
@Service
public class EventServiceImpl implements EventService {

  private static final Logger log = LoggerFactory.getLogger(EventServiceImpl.class);

  private final SchedulerService schedulerService;
  private final Map<String, Integer> ownedLive = new ConcurrentHashMap<>();

  public EventServiceImpl(SchedulerService schedulerService) {
    this.schedulerService = schedulerService;
  }

  @Override
  public void onLive(String eventId, int partition) {
    Integer previous = ownedLive.putIfAbsent(eventId, partition);
    if (previous == null) {
      schedulerService.schedule(eventId);
      log.info("Event {} is LIVE (partition {}) -> polling scheduled", eventId, partition);
    }
  }

  @Override
  public void onNotLive(String eventId) {
    Integer partition = ownedLive.remove(eventId);
    if (partition != null) {
      schedulerService.cancel(eventId);
      log.info("Event {} is NOT_LIVE -> polling cancelled", eventId);
    }
  }

  @Override
  public void cancelPartitions(Set<Integer> partitions) {
    ownedLive.entrySet().removeIf(entry -> {
      if (partitions.contains(entry.getValue())) {
        schedulerService.cancel(entry.getKey());
        log.info("Released event {} (partition {}) on rebalance", entry.getKey(), entry.getValue());
        return true;
      }
      return false;
    });
  }
}
