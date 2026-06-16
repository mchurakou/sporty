package com.mikalai.scoreapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Mock "external results" service that the tracker polls. Single instance,
 * in-memory, with scores that advance randomly on each call.
 */
@SpringBootApplication
public class ScoreApiApplication {

  public static void main(String[] args) {
    SpringApplication.run(ScoreApiApplication.class, args);
  }
}
