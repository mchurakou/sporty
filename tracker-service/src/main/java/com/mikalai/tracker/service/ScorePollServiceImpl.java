package com.mikalai.tracker.service;

import com.mikalai.tracker.client.ScoreApiClient;
import com.mikalai.tracker.dto.Score;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Default {@link ScorePollService}: fetch the score and publish it to the
 * {@code score-updates} topic (keyed by eventId for per-event ordering). Fully
 * guarded so a failed fetch or publish only logs and waits for the next 10s tick.
 */
@Service
public class ScorePollServiceImpl implements ScorePollService {

  private static final Logger log = LoggerFactory.getLogger(ScorePollServiceImpl.class);

  private final ScoreApiClient client;
  private final KafkaTemplate<String, Object> kafkaTemplate;
  private final String topic;

  public ScorePollServiceImpl(
      ScoreApiClient client,
      KafkaTemplate<String, Object> kafkaTemplate,
      @Value("${kafka.topic.score-updates}") String topic) {
    this.client = client;
    this.kafkaTemplate = kafkaTemplate;
    this.topic = topic;
  }

  @Override
  public void poll(String eventId) {
    try {
      Score score = client.fetchScore(eventId);
      publish(score);
    } catch (RuntimeException ex) {
      log.error("Poll tick failed for event {}: {}", eventId, ex.toString());
    }
  }

  private void publish(Score score) {
    kafkaTemplate.send(topic, score.eventId(), score).whenComplete((result, ex) -> {
      if (ex != null) {
        log.error("Failed to publish score for event {}: {}", score.eventId(), ex.toString());
      } else {
        log.info("Published score for event {} -> {} (partition {}, offset {})",
            score.eventId(), score.currentScore(),
            result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
      }
    });
  }
}
