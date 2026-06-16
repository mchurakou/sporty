package com.mikalai.tracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.mikalai.tracker.dto.EventScoreView;
import com.mikalai.tracker.dto.EventStatus;
import com.mikalai.tracker.dto.Event;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * End-to-end test: a real Kafka broker (Testcontainers) and a
 * deterministic external API (WireMock). POST live -> tick -> publish ->
 * read-model consumer -> the event appears in {@code GET /scores}. Skipped
 * automatically when Docker is unavailable.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class TrackerEndToEndIT {

  @Container
  static final KafkaContainer KAFKA =
      new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.0"));

  static final WireMockServer WIRE_MOCK =
      new WireMockServer(WireMockConfiguration.options().dynamicPort());

  static {
    WIRE_MOCK.start();
    WIRE_MOCK.stubFor(WireMock.get(WireMock.urlPathMatching("/score/.*"))
        .willReturn(WireMock.okJson("{\"eventId\":\"e2e\",\"currentScore\":\"1:0\"}")));
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    registry.add("score.api.base-url", WIRE_MOCK::baseUrl);
    registry.add("score.poll.interval", () -> "500ms");
    registry.add("kafka.topic.event-status-partitions", () -> "1");
    registry.add("kafka.topic.score-updates-partitions", () -> "1");
  }

  @AfterAll
  static void stopWireMock() {
    WIRE_MOCK.stop();
  }

  @LocalServerPort
  private int port;

  @Test
  void liveEventIsPolledAndAppearsInReadModel() {
    RestClient rest = RestClient.create();
    String base = "http://localhost:" + port;

    rest.post()
        .uri(base + "/events/status")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new Event("e2e", EventStatus.LIVE))
        .retrieve()
        .toBodilessEntity();

    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
      EventScoreView[] views = rest.get()
          .uri(base + "/scores")
          .retrieve()
          .body(EventScoreView[].class);
      assertThat(views).isNotNull();
      assertThat(Arrays.stream(views).anyMatch(view -> "e2e".equals(view.eventId()))).isTrue();
    });
  }
}
