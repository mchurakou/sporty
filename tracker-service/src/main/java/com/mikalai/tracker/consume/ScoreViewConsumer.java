package com.mikalai.tracker.consume;

import com.mikalai.tracker.dto.Score;
import com.mikalai.tracker.store.ScoreViewStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Read-model consumer on {@code score-updates}. Uses a group id that is unique
 * per instance ({@code score-view-<uuid>}) reading from earliest, so every
 * instance reads ALL partitions and holds the complete score view.
 */
@Component
public class ScoreViewConsumer {

  private static final Logger log = LoggerFactory.getLogger(ScoreViewConsumer.class);

  private final ScoreViewStore store;

  public ScoreViewConsumer(ScoreViewStore store) {
    this.store = store;
  }

  @KafkaListener(
      topics = "${kafka.topic.score-updates}",
      groupId = "${score.view.group-id}",
      containerFactory = "scoreViewKafkaListenerContainerFactory")
  public void onScore(@Payload Score score) {
    store.apply(score);
    log.debug("Read-model updated for event {} -> {}", score.eventId(), score.currentScore());
  }
}
