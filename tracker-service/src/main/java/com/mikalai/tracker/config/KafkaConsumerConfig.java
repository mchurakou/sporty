package com.mikalai.tracker.config;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.dto.Score;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.CooperativeStickyAssignor;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Two consumer factories backing the two consumer groups:
 * the {@code score-tracker} ownership consumer on {@code event-status} and the
 * per-instance read-model consumer on {@code score-updates}. Both use the
 * cooperative-sticky assignor and wrap the JSON deserializer in an
 * {@link ErrorHandlingDeserializer} so a poison record can't stall the consumer.
 */
@Configuration
public class KafkaConsumerConfig {

  private Map<String, Object> baseConsumerProps(String bootstrapServers) {
    Map<String, Object> props = new HashMap<>();
    props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
    props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JacksonJsonDeserializer.class);
    props.put(JacksonJsonDeserializer.TRUSTED_PACKAGES, "com.mikalai.tracker.dto");
    props.put(JacksonJsonDeserializer.USE_TYPE_INFO_HEADERS, false);
    props.put(ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG,
        CooperativeStickyAssignor.class.getName());
    props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    return props;
  }

  @Bean
  public ConsumerFactory<String, Event> eventStatusConsumerFactory(
      @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers) {
    Map<String, Object> props = baseConsumerProps(bootstrapServers);
    props.put(JacksonJsonDeserializer.VALUE_DEFAULT_TYPE, Event.class.getName());
    return new DefaultKafkaConsumerFactory<>(props);
  }

  @Bean
  public ConcurrentKafkaListenerContainerFactory<String, Event>
      eventStatusKafkaListenerContainerFactory(
          ConsumerFactory<String, Event> eventStatusConsumerFactory) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, Event>();
    factory.setConsumerFactory(eventStatusConsumerFactory);
    factory.setCommonErrorHandler(new DefaultErrorHandler(new FixedBackOff(1000L, 2L)));
    return factory;
  }

  @Bean
  public ConsumerFactory<String, Score> scoreViewConsumerFactory(
      @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers) {
    Map<String, Object> props = baseConsumerProps(bootstrapServers);
    props.put(JacksonJsonDeserializer.VALUE_DEFAULT_TYPE, Score.class.getName());
    return new DefaultKafkaConsumerFactory<>(props);
  }

  @Bean
  public ConcurrentKafkaListenerContainerFactory<String, Score>
      scoreViewKafkaListenerContainerFactory(
          ConsumerFactory<String, Score> scoreViewConsumerFactory) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, Score>();
    factory.setConsumerFactory(scoreViewConsumerFactory);
    factory.setCommonErrorHandler(new DefaultErrorHandler(new FixedBackOff(1000L, 2L)));
    return factory;
  }
}
