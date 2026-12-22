package com.booking_schedule.examine.service;

import com.booking_schedule.examine.dto.event.NotificationCreatedEvent;
import com.booking_schedule.examine.entity.NotificationEmailDelivery;
import com.booking_schedule.examine.entity.User;
import com.booking_schedule.examine.repository.NotificationEmailDeliveryRepository;
import com.booking_schedule.examine.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationEmailService {
    private static final String SENT = "SENT";
    private static final String SKIPPED_NO_EMAIL = "SKIPPED_NO_EMAIL";
    private static final String SKIPPED_USER_NOT_FOUND = "SKIPPED_USER_NOT_FOUND";

    private final NotificationEmailDeliveryRepository deliveries;
    private final UserRepository users;
    private final TransactionalEmailSender emailSender;

    public void deliver(NotificationCreatedEvent event) {
        if (deliveries.existsById(event.eventId())) {
            log.debug("Email delivery already recorded for notification event {}", event.eventId());
            return;
        }

        User user = users.findById(event.userId()).orElse(null);
        if (user == null) {
            deliveries.save(NotificationEmailDelivery.builder()
                    .eventId(event.eventId())
                    .userId(event.userId())
                    .status(SKIPPED_USER_NOT_FOUND)
                    .build());
            log.warn("Skipping email for notification event {}; user {} no longer exists", event.eventId(), event.userId());
            return;
        }

        String email = user.getEmail();
        if (!StringUtils.hasText(email)) {
            deliveries.save(NotificationEmailDelivery.builder()
                    .eventId(event.eventId())
                    .userId(event.userId())
                    .status(SKIPPED_NO_EMAIL)
                    .build());
            log.warn("Skipping email for notification event {}; user {} has no registered email", event.eventId(), event.userId());
            return;
        }
        email = email.trim();

        String recipientName = StringUtils.hasText(user.getFullName()) ? user.getFullName() : user.getUsername();
        String messageId;
        try {
            messageId = emailSender.send(email, recipientName, subject(event.title()), htmlContent(recipientName, event));
        } catch (RuntimeException exception) {
            log.error("Notification email send failed: eventId={}, userId={}, recipientEmail={}, notificationType={}",
                    event.eventId(), user.getId(), email, event.notificationType(), exception);
            throw exception;
        }
        deliveries.save(NotificationEmailDelivery.builder()
                .eventId(event.eventId())
                .userId(user.getId())
                .status(SENT)
                .providerMessageId(messageId)
                .sentAt(LocalDateTime.now())
                .build());
        log.info("Brevo accepted notification email: eventId={}, userId={}, recipientEmail={}, notificationType={}, providerMessageId={}",
                event.eventId(), user.getId(), email, event.notificationType(), messageId);
    }

    private String subject(String title) {
        String safeTitle = StringUtils.hasText(title) ? title.trim() : "Bạn có thông báo mới";
        return "Booking Schedule - " + safeTitle;
    }

    private String htmlContent(String recipientName, NotificationCreatedEvent event) {
        String safeName = HtmlUtils.htmlEscape(recipientName == null ? "bạn" : recipientName);
        String safeTitle = HtmlUtils.htmlEscape(event.title() == null ? "Thông báo mới" : event.title());
        String safeContent = HtmlUtils.htmlEscape(event.content() == null ? "Bạn có cập nhật mới về lịch khám." : event.content())
                .replace("\n", "<br>");
        return "<html><body><p>Xin chào " + safeName + ",</p><h2>" + safeTitle + "</h2><p>" + safeContent
                + "</p><p>Đăng nhập vào Booking Schedule để xem chi tiết.</p></body></html>";
    }
}
