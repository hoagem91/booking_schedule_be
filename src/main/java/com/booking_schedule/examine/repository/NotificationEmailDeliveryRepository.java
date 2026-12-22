package com.booking_schedule.examine.repository;

import com.booking_schedule.examine.entity.NotificationEmailDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface NotificationEmailDeliveryRepository extends JpaRepository<NotificationEmailDelivery, String> {}
