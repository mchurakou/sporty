package com.mikalai.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.mikalai.tracker.dto.Score;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

/**
 * Slice test for the external API client using a mocked HTTP server, focused on
 * the transient-vs-permanent classification that drives {@code @Retryable}.
 */
class ScoreApiClientTest {

  private MockRestServiceServer server;
  private ScoreApiClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl("http://score-service");
    server = MockRestServiceServer.bindTo(builder).build();
    client = new ScoreApiClient(builder.build());
  }

  @Test
  void fetchesAndMapsScore() {
    server.expect(requestTo("http://score-service/score/1234"))
        .andRespond(withSuccess(
            "{\"eventId\":\"1234\",\"currentScore\":\"2:1\"}", MediaType.APPLICATION_JSON));

    Score response = client.fetchScore("1234");

    assertThat(response.eventId()).isEqualTo("1234");
    assertThat(response.currentScore()).isEqualTo("2:1");
    server.verify();
  }

  @Test
  void serverErrorSurfacesAsRetryableServerException() {
    server.expect(requestTo("http://score-service/score/err"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    // 5xx -> HttpServerErrorException, which @Retryable includes.
    assertThatThrownBy(() -> client.fetchScore("err"))
        .isInstanceOf(HttpServerErrorException.class);
  }

  @Test
  void tooManyRequestsMappedToTransient() {
    server.expect(requestTo("http://score-service/score/busy"))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

    // 429 -> re-mapped to the retryable TransientScoreApiException.
    assertThatThrownBy(() -> client.fetchScore("busy"))
        .isInstanceOf(TransientScoreApiException.class);
  }

  @Test
  void notFoundIsNotRetryable() {
    server.expect(requestTo("http://score-service/score/missing"))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));

    // 404 -> plain HttpClientErrorException, deliberately NOT a transient/retryable type.
    assertThatThrownBy(() -> client.fetchScore("missing"))
        .isInstanceOf(HttpClientErrorException.class)
        .isNotInstanceOf(TransientScoreApiException.class);
  }
}
