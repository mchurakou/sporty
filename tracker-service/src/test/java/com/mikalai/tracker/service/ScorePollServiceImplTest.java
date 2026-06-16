package com.mikalai.tracker.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikalai.tracker.client.ScoreApiClient;
import com.mikalai.tracker.dto.Score;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.web.client.RestClientException;

/**
 * Unit tests for the per-tick poll body: transform + publish on the happy path
 * and resilience under both <em>fetch</em> and <em>publish</em> failures
 * (requirement E: message publication under normal AND error conditions).
 */
class ScorePollServiceImplTest {

  private static final String TOPIC = "score-updates";

  private final ScoreApiClient client = mock(ScoreApiClient.class);
  @SuppressWarnings("unchecked")
  private final KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
  private final ScorePollService service =
      new ScorePollServiceImpl(client, kafkaTemplate, TOPIC);

  @Test
  void fetchesAndPublishesScore() {
    Score score = new Score("1234", "1:0");
    when(client.fetchScore("1234")).thenReturn(score);
    when(kafkaTemplate.send(eq(TOPIC), eq("1234"), any()))
        .thenReturn(CompletableFuture.completedFuture(sendResult()));

    service.poll("1234");

    verify(kafkaTemplate).send(TOPIC, "1234", score);
  }

  @Test
  void fetchFailureIsSwallowedAndNothingPublished() {
    when(client.fetchScore("1234")).thenThrow(new RestClientException("upstream down"));

    assertThatCode(() -> service.poll("1234")).doesNotThrowAnyException();

    verify(kafkaTemplate, never()).send(anyString(), anyString(), any());
  }

  @Test
  void publishFailureIsSwallowed() {
    Score score = new Score("1234", "2:1");
    when(client.fetchScore("1234")).thenReturn(score);
    when(kafkaTemplate.send(eq(TOPIC), eq("1234"), any()))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

    assertThatCode(() -> service.poll("1234")).doesNotThrowAnyException();

    verify(kafkaTemplate).send(TOPIC, "1234", score);
  }

  private static SendResult<String, Object> sendResult() {
    // Build a real SendResult — its getRecordMetadata() is final and cannot be mocked.
    ProducerRecord<String, Object> record = new ProducerRecord<>(TOPIC, "1234", "1:0");
    RecordMetadata metadata =
        new RecordMetadata(new TopicPartition(TOPIC, 0), 0L, 0, 0L, 0, 0);
    return new SendResult<>(record, metadata);
  }
}
