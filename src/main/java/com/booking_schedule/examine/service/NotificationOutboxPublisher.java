package com.booking_schedule.examine.service;

import com.booking_schedule.examine.entity.NotificationOutbox;
import com.booking_schedule.examine.repository.NotificationOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationOutboxPublisher {
    private static final int BATCH_SIZE = 50;
    private static final int ERROR_MAX_LENGTH = 1000;

    private final NotificationOutboxRepository outbox;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Value("${app.kafka.notification-topic:examine.notifications.v1}")
    private String topic;

    @Scheduled(fixedDelayString = "${app.kafka.outbox-publish-interval-ms:5000}")
    public void publishPending() {
        for (NotificationOutbox event : outbox.findByPublishedAtIsNullOrderByCreatedAtAsc(PageRequest.of(0, BATCH_SIZE))) {
            publish(event);
        }
    }

    private void publish(NotificationOutbox event) {
        try {
            kafkaTemplate.send(topic, event.getUserId().toString(), event.getPayload()).get(10, TimeUnit.SECONDS);
            outbox.markPublished(event.getEventId(), LocalDateTime.now());
            log.debug("Published notification event {} to {}", event.getEventId(), topic);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (message.length() > ERROR_MAX_LENGTH) message = message.substring(0, ERROR_MAX_LENGTH);
            outbox.markAttemptFailed(event.getEventId(), message);
            log.warn("Could not publish notification event {}; it will be retried", event.getEventId(), e);
        }
    }
}
