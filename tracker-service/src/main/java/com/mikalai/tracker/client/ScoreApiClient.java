package com.mikalai.tracker.client;

import com.mikalai.tracker.dto.Score;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Calls the external score API ({@code GET {base}/score/{eventId}}).
 *
 * <p>Failures are classified by status code so retries are spent only on
 * <em>transient</em> problems:
 * <ul>
 *   <li><b>Retried</b> with exponential backoff: 5xx ({@link HttpServerErrorException}),
 *       connect/read timeouts and I/O ({@link ResourceAccessException}), and the
 *       transient 4xx codes 408/429 (re-mapped to {@link TransientScoreApiException}).</li>
 *   <li><b>Not retried</b> (fail fast): every other 4xx client error
 *       (400/403/404/...), which would not recover by retrying.</li>
 * </ul>
 * Once attempts are exhausted the error propagates to the caller, which logs and
 * skips the tick (the next 10s tick retries from scratch).
 */
@Component
public class ScoreApiClient {

  private static final Logger log = LoggerFactory.getLogger(ScoreApiClient.class);

  private final RestClient restClient;

  public ScoreApiClient(RestClient scoreApiRestClient) {
    this.restClient = scoreApiRestClient;
  }

  @Retryable(
      includes = {
          HttpServerErrorException.class,
          ResourceAccessException.class,
          TransientScoreApiException.class
      },
      maxRetries = 2,
      delay = 200,
      timeUnit = TimeUnit.MILLISECONDS,
      multiplier = 2.0)
  public Score fetchScore(String eventId) {
    Score response = restClient.get()
        .uri("/score/{eventId}", eventId)
        .retrieve()
        // 5xx keep RestClient's default handling (-> HttpServerErrorException, retried).
        // Re-map only the transient 4xx codes so they retry; all other 4xx stay
        // as the default HttpClientErrorException, which is NOT retried.
        .onStatus(ScoreApiClient::isTransientClientError, (request, res) -> {
          log.warn("Transient {} from score API for event {} — will retry",
              res.getStatusCode(), eventId);
          throw new TransientScoreApiException(
              "Transient error from score API for event " + eventId + ": " + res.getStatusCode());
        })
        .body(Score.class);
    if (response == null) {
      throw new TransientScoreApiException("Empty body from score API for event " + eventId);
    }
    log.debug("Fetched score for event {}: {}", eventId, response.currentScore());
    return response;
  }

  /** 408 Request Timeout and 429 Too Many Requests are the 4xx codes worth retrying. */
  private static boolean isTransientClientError(HttpStatusCode status) {
    return status.value() == HttpStatus.REQUEST_TIMEOUT.value()
        || status.value() == HttpStatus.TOO_MANY_REQUESTS.value();
  }
}
