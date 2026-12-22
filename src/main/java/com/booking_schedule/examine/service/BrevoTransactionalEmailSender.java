package com.booking_schedule.examine.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;

@Service
@RequiredArgsConstructor
public class BrevoTransactionalEmailSender implements TransactionalEmailSender {
    private final RestClient.Builder restClientBuilder;

    @Value("${app.notification.email.brevo.base-url:https://api.brevo.com}")
    private String baseUrl;

    @Value("${app.notification.email.brevo.api-key:}")
    private String apiKey;

    @Value("${app.notification.email.brevo.sender-name:Examine Clinic}")
    private String senderName;

    @Value("${app.notification.email.brevo.sender-email:}")
    private String senderEmail;

    @Override
    public String send(String recipientEmail, String recipientName, String subject, String htmlContent) {
        if (!StringUtils.hasText(apiKey)) {
            throw new IllegalStateException("BREVO_API_KEY is required when notification email is enabled");
        }
        if (!StringUtils.hasText(senderEmail)) {
            throw new IllegalStateException("BREVO_SENDER_EMAIL is required when notification email is enabled");
        }

        BrevoEmailRequest request = new BrevoEmailRequest(
                new BrevoContact(senderName, senderEmail),
                List.of(new BrevoContact(recipientName, recipientEmail)),
                subject,
                htmlContent);

        BrevoEmailResponse response = restClientBuilder.clone()
                .baseUrl(baseUrl)
                .build()
                .post()
                .uri("/v3/smtp/email")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("api-key", apiKey)
                .body(request)
                .retrieve()
                .body(BrevoEmailResponse.class);

        return response == null ? null : response.messageId();
    }

    private record BrevoEmailRequest(BrevoContact sender, List<BrevoContact> to, String subject, String htmlContent) {}

    private record BrevoContact(String name, String email) {}

    private record BrevoEmailResponse(String messageId) {}
}
