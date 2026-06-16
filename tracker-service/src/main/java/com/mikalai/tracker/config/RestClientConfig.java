package com.mikalai.tracker.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Builds the {@link RestClient} used to poll the external score API, with
 * bounded connect/read timeouts so a slow upstream can't hang a poll.
 */
@Configuration
public class RestClientConfig {

  @Bean
  public RestClient scoreApiRestClient(
      @Value("${score.api.base-url}") String baseUrl,
      @Value("${score.api.connect-timeout:2s}") Duration connectTimeout,
      @Value("${score.api.read-timeout:3s}") Duration readTimeout) {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(connectTimeout);
    requestFactory.setReadTimeout(readTimeout);
    return RestClient.builder()
        .baseUrl(baseUrl)
        .requestFactory(requestFactory)
        .build();
  }
}
