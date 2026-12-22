package com.booking_schedule.examine.dto.event;

import java.time.LocalDateTime;

public record NotificationCreatedEvent(
        String eventId,
        String eventType,
        LocalDateTime occurredAt,
        Long notificationId,
        Long userId,
        String title,
        String content,
        String notificationType,
        Long referenceId) {}
