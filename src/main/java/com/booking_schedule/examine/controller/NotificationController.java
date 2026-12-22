package com.booking_schedule.examine.controller;

import com.booking_schedule.examine.dto.response.ApiResponse;
import com.booking_schedule.examine.dto.response.NotificationPageResponse;
import com.booking_schedule.examine.dto.response.NotificationReadAllResponse;
import com.booking_schedule.examine.dto.response.NotificationResponse;
import com.booking_schedule.examine.dto.response.NotificationUnreadCountResponse;
import com.booking_schedule.examine.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService service;

    @GetMapping
    public ApiResponse<NotificationPageResponse> list(
            Principal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return ApiResponse.<NotificationPageResponse>builder()
                .result(service.list(username(principal), page, size, unreadOnly)).build();
    }

    @GetMapping("/unread-count")
    public ApiResponse<NotificationUnreadCountResponse> unreadCount(Principal principal) {
        return ApiResponse.<NotificationUnreadCountResponse>builder()
                .result(service.unreadCount(username(principal))).build();
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<NotificationResponse> markRead(Principal principal, @PathVariable Long id) {
        return ApiResponse.<NotificationResponse>builder()
                .result(service.markRead(username(principal), id)).build();
    }

    @PatchMapping("/read-all")
    public ApiResponse<NotificationReadAllResponse> markAllRead(Principal principal) {
        return ApiResponse.<NotificationReadAllResponse>builder()
                .result(service.markAllRead(username(principal))).build();
    }

    private String username(Principal principal) {
        return principal == null ? null : principal.getName();
    }
}