package org.example.stockradar.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.example.stockradar.global.exception.BusinessException;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Configuration
public class KafkaConsumerConfig {

    public static final String NOTIFICATION_DLQ_TOPIC = "dlq-notification-events";

    /**
     * 처리에 실패한 알림 이벤트를 DLQ로 보낸다. 파티션은 Kafka가 고른다(-1): DLQ 토픽의 파티션 수가 원본보다 적어도 실패하지 않게.
     * 역직렬화에 실패한 메시지는 원본 바이트 그대로 보내야 하므로 byte[] 전용 템플릿을 따로 둔다.
     */
    @Bean
    public DeadLetterPublishingRecoverer deadLetterPublishingRecoverer(KafkaTemplate<String, Object> kafkaTemplate,
                                                                       KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>(kafkaProperties.buildProducerProperties(null));
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        KafkaTemplate<String, byte[]> bytesTemplate = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props));

        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, bytesTemplate);
        templates.put(Object.class, kafkaTemplate);
        return new DeadLetterPublishingRecoverer(templates, (record, ex) -> {
            log.error("알림 이벤트 처리 실패, DLQ로 보냄: {}-{}@{}, 원인={}",
                    record.topic(), record.partition(), record.offset(), rootMessage(ex));
            return new TopicPartition(NOTIFICATION_DLQ_TOPIC, -1);
        });
    }

    /**
     * 알림 Consumer 실패 처리: 1초 간격 3회 재시도 후 DLQ.
     * 재시도해도 결과가 같은 예외(역직렬화 실패, BusinessException)는 바로 DLQ로 보낸다.
     * 오프셋은 처리 성공 또는 DLQ 발행 뒤에만 커밋된다 (컨테이너 기본값: enable.auto.commit=false).
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(DeadLetterPublishingRecoverer deadLetterPublishingRecoverer) {
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(deadLetterPublishingRecoverer, new FixedBackOff(1000L, 3L));
        errorHandler.addNotRetryableExceptions(BusinessException.class);
        return errorHandler;
    }

    /**
     * 알림 이벤트(notification-events) 전용. Producer의 JsonSerializer가 붙인 타입 헤더로 NotificationEvent를 읽는다.
     * JSON이 깨진 메시지는 ErrorHandlingDeserializer가 예외로 바꿔 에러 핸들러에 넘긴다 (같은 메시지를 계속 다시 읽지 않게).
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> kafkaListenerContainerFactory(
            KafkaProperties kafkaProperties,
            DefaultErrorHandler kafkaErrorHandler) {
        Map<String, Object> props = new HashMap<>(kafkaProperties.buildConsumerProperties(null));
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class);
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "org.example.stockradar.feature.notification.dto");

        ConcurrentKafkaListenerContainerFactory<String, Object> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(props));
        factory.setCommonErrorHandler(kafkaErrorHandler);
        return factory;
    }

    /**
     * 크롤러 수집 결과(crawl-results) 전용. 크롤러(Python)는 Java 타입 헤더를 보내지 않으므로 문자열로 받는다.
     * 저장 실패는 1초 간격 2회 재시도 후 로그를 남기고 넘긴다 (다음 수집 주기에 같은 상품이 다시 들어온다).
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> crawlResultListenerContainerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = new HashMap<>(kafkaProperties.buildConsumerProperties(null));
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        ConcurrentKafkaListenerContainerFactory<String, String> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(props));
        factory.setCommonErrorHandler(new DefaultErrorHandler(new FixedBackOff(1000L, 2L)));
        return factory;
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
