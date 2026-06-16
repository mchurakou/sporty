package com.mikalai.tracker.web;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.dto.EventStatus;
import com.mikalai.tracker.service.EventStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Slice test for status validation and delegation to the service. */
@WebMvcTest(controllers = EventStatusController.class)
class EventStatusControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private EventStatusService eventStatusService;

  @Test
  void acceptsLiveStatusAndDelegates() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"eventId\":\"1234\",\"status\":\"LIVE\"}"))
        .andExpect(status().isAccepted());

    verify(eventStatusService).updateStatus(new Event("1234", EventStatus.LIVE));
  }

  @Test
  void acceptsNotLiveStatusAndDelegates() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"eventId\":\"1234\",\"status\":\"NOT_LIVE\"}"))
        .andExpect(status().isAccepted());

    verify(eventStatusService).updateStatus(new Event("1234", EventStatus.NOT_LIVE));
  }

  @Test
  void rejectsBlankEventId() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"eventId\":\"\",\"status\":\"LIVE\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rejectsMissingStatus() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"eventId\":\"1234\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rejectsInvalidStatusEnum() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"eventId\":\"1234\",\"status\":\"MAYBE\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rejectsMalformedJson() throws Exception {
    mockMvc.perform(post("/events/status")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{ not json"))
        .andExpect(status().isBadRequest());
  }
}
