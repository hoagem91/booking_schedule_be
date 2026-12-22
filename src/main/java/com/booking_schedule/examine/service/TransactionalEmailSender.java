package com.booking_schedule.examine.service;

public interface TransactionalEmailSender {
    String send(String recipientEmail, String recipientName, String subject, String htmlContent);
}
