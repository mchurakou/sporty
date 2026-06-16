package com.mikalai.tracker.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Declares the two Kafka topics with opposite cleanup policies:
 * {@code event-status} is compacted (live/not-live state), {@code score-updates}
 * uses delete retention (score stream). Partitions and retention are configured
 * per topic in {@code application.yml}. Replicas = 1 for local single-broker dev.
 */
@Configuration
public class TopicConfig {

  /**
   * Compacted state topic. Kafka keeps the latest record per key (eventId), so the
   * live-set survives restarts by replaying the log — no separate database.
   *
   * <p>{@code delete.retention.ms} bounds how long tombstones (NOT_LIVE) and
   * superseded records linger after compaction before physical deletion (24h).
   * Compaction cadence is left at Kafka's defaults — fine for a low-volume state topic.
   */
  @Bean
  public NewTopic eventStatusTopic(
      @Value("${kafka.topic.event-status}") String name,
      @Value("${kafka.topic.event-status-partitions}") int partitions,
      @Value("${kafka.topic.event-status-delete-retention-ms}") String deleteRetentionMs) {
    return TopicBuilder.name(name)
        .partitions(partitions)
        .replicas(1)
        .compact()
        .config("delete.retention.ms", deleteRetentionMs)
        .build();
  }

  /**
   * Score stream topic. Plain delete retention keeps the full score history for a
   * bounded time window ({@code retention.ms} = 7d), then ages records out by time.
   * No size cap ({@code retention.bytes}) is set: the stream is low-volume (one small
   * record per live event every 10s) and bounding by time is simpler and sufficient
   * here. A size cap matters when volume is unpredictable and disk must be protected.
   */
  @Bean
  public NewTopic scoreUpdatesTopic(
      @Value("${kafka.topic.score-updates}") String name,
      @Value("${kafka.topic.score-updates-partitions}") int partitions,
      @Value("${kafka.topic.score-updates-retention-ms}") String retentionMs) {
    return TopicBuilder.name(name)
        .partitions(partitions)
        .replicas(1)
        .config("retention.ms", retentionMs)
        .build();
  }
}
