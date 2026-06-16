package com.mikalai.tracker.service;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.dto.EventStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Default {@link EventStatusService}. Produces the status change to the compacted
 * {@code event-status} topic (key = eventId): {@code LIVE} as a message,
 * {@code NOT_LIVE} as a tombstone (null value) that compaction later removes.
 */
@Service
public class EventStatusServiceImpl implements EventStatusService {

  private static final Logger log = LoggerFactory.getLogger(EventStatusServiceImpl.class);

  private final KafkaTemplate<String, Object> kafkaTemplate;
  private final String topic;

  public EventStatusServiceImpl(
      KafkaTemplate<String, Object> kafkaTemplate,
      @Value("${kafka.topic.event-status}") String topic) {
    this.kafkaTemplate = kafkaTemplate;
    this.topic = topic;
  }

  @Override
  public void updateStatus(Event event) {
    log.info("Status update: eventId={} status={}", event.eventId(), event.status());
    // LIVE -> publish the event; NOT_LIVE -> null tombstone that compaction later removes.
    Event value = event.status() == EventStatus.LIVE ? event : null;
    kafkaTemplate.send(topic, event.eventId(), value);
  }
}
