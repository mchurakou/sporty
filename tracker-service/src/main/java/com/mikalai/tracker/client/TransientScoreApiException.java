package com.mikalai.tracker.client;

import org.springframework.web.client.RestClientException;

/**
 * Marks a <em>transient</em> score-API failure that is worth retrying — e.g. a
 * retryable 4xx (408 Request Timeout, 429 Too Many Requests) or an empty body.
 * 5xx and I/O/timeout failures already surface as {@code HttpServerErrorException}
 * / {@code ResourceAccessException}; this type covers the cases that would
 * otherwise be indistinguishable from a non-retryable client error.
 */
public class TransientScoreApiException extends RestClientException {

  public TransientScoreApiException(String message) {
    super(message);
  }
}
