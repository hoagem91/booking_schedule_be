package com.booking_schedule.examine.service;

import com.booking_schedule.examine.dto.event.NotificationCreatedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "app.notification.email", name = "enabled", havingValue = "true")
public class NotificationEmailListener {
    private final ObjectMapper objectMapper;
    private final NotificationEmailService notificationEmailService;

    @KafkaListener(topics = "${app.kafka.notification-topic:examine.notifications.v1}",
            groupId = "${spring.kafka.consumer.group-id:examine-notification-email}")
    public void consume(String payload) throws Exception {
        NotificationCreatedEvent event = objectMapper.readValue(payload, NotificationCreatedEvent.class);
        if (!"NOTIFICATION_CREATED".equals(event.eventType()) || event.eventId() == null || event.userId() == null) {
            throw new IllegalArgumentException("Invalid notification event for email delivery");
        }
        notificationEmailService.deliver(event);
    }
}
