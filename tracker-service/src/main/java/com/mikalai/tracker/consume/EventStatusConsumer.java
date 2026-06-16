package com.mikalai.tracker.consume;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.dto.EventStatus;
import com.mikalai.tracker.service.EventService;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Ownership consumer on the compacted {@code event-status} topic (shared group
 * {@code score-tracker}). Kafka shards partitions across instances, so each
 * instance schedules only the events on its owned partitions.
 *
 * <p>As a {@link ConsumerSeekAware} it rebuilds state from the changelog:
 * on assignment it seeks owned partitions to the beginning (replay the compacted
 * log); on revocation it cancels the schedules for the partitions it lost.
 */
@Component
public class EventStatusConsumer implements ConsumerSeekAware {

  private static final Logger log = LoggerFactory.getLogger(EventStatusConsumer.class);

  private final EventService eventService;

  public EventStatusConsumer(EventService eventService) {
    this.eventService = eventService;
  }

  @KafkaListener(
      topics = "${kafka.topic.event-status}",
      groupId = "${score.tracker.group-id}",
      containerFactory = "eventStatusKafkaListenerContainerFactory")
  public void onStatus(
      @Header(KafkaHeaders.RECEIVED_KEY) String eventId,
      @Payload(required = false) Event event,
      @Header(KafkaHeaders.RECEIVED_PARTITION) int partition) {
    if (event == null || event.status() == EventStatus.NOT_LIVE) {
      eventService.onNotLive(eventId);
    } else {
      eventService.onLive(eventId, partition);
    }
  }

  @Override
  public void onPartitionsAssigned(
      Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
    // Replay the compacted partition to rebuild the owned live-set.
    assignments.keySet()
        .forEach(tp -> callback.seekToBeginning(tp.topic(), tp.partition()));
    if (!assignments.isEmpty()) {
      log.info("Assigned {} -> replaying event-status to rebuild owned live-set",
          assignments.keySet());
    }
  }

  @Override
  public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
    Set<Integer> revoked =
        partitions.stream().map(TopicPartition::partition).collect(Collectors.toSet());
    if (!revoked.isEmpty()) {
      log.info("Revoked partitions {} -> cancelling owned schedules", revoked);
      eventService.cancelPartitions(revoked);
    }
  }
}
