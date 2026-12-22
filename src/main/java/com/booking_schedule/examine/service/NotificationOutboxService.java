package com.booking_schedule.examine.service;

import com.booking_schedule.examine.dto.event.NotificationCreatedEvent;
import com.booking_schedule.examine.entity.Notification;
import com.booking_schedule.examine.entity.NotificationOutbox;
import com.booking_schedule.examine.repository.NotificationOutboxRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationOutboxService {
    private final NotificationOutboxRepository outbox;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Notification notification) {
        String eventId = UUID.randomUUID().toString();
        NotificationCreatedEvent event = new NotificationCreatedEvent(
                eventId,
                "NOTIFICATION_CREATED",
                LocalDateTime.now(),
                notification.getId(),
                notification.getUser().getId(),
                notification.getTitle(),
                notification.getContent(),
                notification.getType(),
                notification.getReferenceId());
        try {
            outbox.save(NotificationOutbox.builder()
                    .eventId(eventId)
                    .userId(notification.getUser().getId())
                    .payload(objectMapper.writeValueAsString(event))
                    .build());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize notification event", e);
        }
    }
}
