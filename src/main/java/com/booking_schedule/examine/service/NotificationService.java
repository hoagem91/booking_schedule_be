package com.booking_schedule.examine.service;

import com.booking_schedule.examine.dto.response.NotificationPageResponse;
import com.booking_schedule.examine.dto.response.NotificationReadAllResponse;
import com.booking_schedule.examine.dto.response.NotificationResponse;
import com.booking_schedule.examine.dto.response.NotificationUnreadCountResponse;
import com.booking_schedule.examine.entity.Notification;
import com.booking_schedule.examine.exception.AppException;
import com.booking_schedule.examine.exception.ErrorCode;
import com.booking_schedule.examine.repository.NotificationRepository;
import com.booking_schedule.examine.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {
    private final NotificationRepository notifications;
    private final UserRepository users;

    public NotificationPageResponse list(String username, int page, int size, boolean unreadOnly) {
        if (page < 0 || size < 1 || size > 100) {
            throw new AppException(ErrorCode.NOTIFICATION_INVALID_REQUEST);
        }
        Long userId = currentUserId(username);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = unreadOnly
                ? notifications.findUnreadByUserId(userId, pageable)
                : notifications.findByUserId(userId, pageable);
        return NotificationPageResponse.from(result.map(this::toResponse));
    }

    public NotificationUnreadCountResponse unreadCount(String username) {
        return new NotificationUnreadCountResponse(notifications.countUnreadByUserId(currentUserId(username)));
    }

    @Transactional
    public NotificationResponse markRead(String username, Long id) {
        Long userId = currentUserId(username);
        Notification notification = notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new AppException(ErrorCode.NOTIFICATION_NOT_FOUND));
        notification.setIsRead(true);
        return toResponse(notification);
    }

    @Transactional
    public NotificationReadAllResponse markAllRead(String username) {
        return new NotificationReadAllResponse(notifications.markAllReadByUserId(currentUserId(username)));
    }

    private Long currentUserId(String username) {
        if (username == null || username.isBlank()) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        return users.findByUsername(username)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED)).getId();
    }

    private NotificationResponse toResponse(Notification notification) {
        return NotificationResponse.builder()
                .id(notification.getId())
                .userId(notification.getUser().getId())
                .title(notification.getTitle())
                .content(notification.getContent())
                .type(notification.getType())
                .isRead(Boolean.TRUE.equals(notification.getIsRead()))
                .referenceId(notification.getReferenceId())
                .createdAt(notification.getCreatedAt())
                .build();
    }
}