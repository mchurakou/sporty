package com.mikalai.scoreapi.web;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikalai.scoreapi.service.MatchScoreService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Slice test for the mock score endpoint. */
@WebMvcTest(ScoreController.class)
@Import(MatchScoreService.class)
class ScoreControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @Test
  void returnsAdvancingScoreForEvent() throws Exception {
    mockMvc.perform(get("/score/1234"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.eventId").value("1234"))
        .andExpect(jsonPath("$.currentScore").value(matchesPattern("\\d+:\\d+")));
  }
}
