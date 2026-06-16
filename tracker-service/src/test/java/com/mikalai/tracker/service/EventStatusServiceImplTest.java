package com.mikalai.tracker.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.dto.EventStatus;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

/** Unit tests for the produce/tombstone behaviour of the status service. */
class EventStatusServiceImplTest {

  @SuppressWarnings("unchecked")
  private final KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
  private final EventStatusService service =
      new EventStatusServiceImpl(kafkaTemplate, "event-status");

  @Test
  void liveProducesMessage() {
    service.updateStatus(new Event("1234", EventStatus.LIVE));

    verify(kafkaTemplate).send(eq("event-status"), eq("1234"), any(Event.class));
  }

  @Test
  void notLiveProducesTombstone() {
    service.updateStatus(new Event("1234", EventStatus.NOT_LIVE));

    verify(kafkaTemplate).send(eq("event-status"), eq("1234"), isNull());
  }
}
