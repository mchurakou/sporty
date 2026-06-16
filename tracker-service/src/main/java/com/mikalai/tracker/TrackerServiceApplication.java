package com.mikalai.tracker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;

/**
 * Tracks "live" sports events: for each owned live event it polls the external
 * score API every 10s, transforms the response, and publishes it to Kafka,
 * while exposing an aggregated read-model over REST.
 */
@SpringBootApplication
@EnableResilientMethods
public class TrackerServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(TrackerServiceApplication.class, args);
  }
}
